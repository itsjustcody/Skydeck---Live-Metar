package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.FetchResult
import com.example.data.WeatherRepository
import com.example.data.local.SkyDeckDatabase
import com.example.data.local.StationEntity
import com.example.data.local.UserPreferencesRepository
import com.example.data.location.LocationProvider
import com.example.data.network.AwcApiService
import com.example.model.AirportInfo
import com.example.model.DecodedMetar
import com.example.model.DecodedTaf
import com.example.model.NearbyStationSummary
import com.example.model.PressureUnit
import com.example.model.RunwayEnd
import com.example.model.TempUnit
import com.example.model.UserPreferences
import com.example.model.VoicePlaybackState
import com.example.model.VoiceSource
import com.example.model.VoiceStyle
import com.example.model.WindUnit
import com.example.voice.VoiceBriefingSpeaker
import com.example.voice.VoiceScriptBuilder
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DeckUiState(
    val searchQuery: String = "",
    val activeMetar: DecodedMetar? = null,
    val activeTaf: DecodedTaf? = null,
    val activeAirport: AirportInfo? = null,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val errorBanner: String? = null,
    val selectedTokenIndex: Int? = null,
    val selectedRunwayId: String? = null,
    val selectedRunwayHeadingDeg: Int = 360,
    val isScanningNearby: Boolean = false,
    val nearbyStations: List<NearbyStationSummary> = emptyList(),
    val nearbyError: String? = null,
)

class WeatherDeckViewModel(application: Application) : AndroidViewModel(application) {

    private val moshi = AwcApiService.createMoshi()
    private val apiService = AwcApiService.create(moshi)
    private val database = SkyDeckDatabase.getInstance(application)
    private val repository = WeatherRepository(apiService, database.stationDao(), moshi)
    private val prefsRepository = UserPreferencesRepository(application)
    private val locationProvider = LocationProvider(application)
    private val voiceSpeaker = VoiceBriefingSpeaker(application)

    private val _uiState = MutableStateFlow(DeckUiState())
    val uiState: StateFlow<DeckUiState> = _uiState.asStateFlow()

    val preferences: StateFlow<UserPreferences> = prefsRepository.preferencesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = UserPreferences(),
        )

    val favorites: StateFlow<List<StationEntity>> = repository.favorites
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    val recents: StateFlow<List<StationEntity>> = repository.recents
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    val voiceState: StateFlow<VoicePlaybackState> = voiceSpeaker.state

    private var fetchJob: Job? = null

    init {
        viewModelScope.launch {
            val prefs = prefsRepository.preferencesFlow.first()
            val lastIcao = prefs.lastSelectedIcao
            if (!lastIcao.isNullOrBlank()) {
                val cached = repository.getCachedBundle(lastIcao)
                if (cached != null) {
                    applyBundle(cached.metar, cached.taf, cached.airport, errorBanner = null)
                }
                loadStation(lastIcao, silentRefresh = cached != null)
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query.uppercase().take(8)) }
    }

    fun submitSearch() {
        val query = _uiState.value.searchQuery.trim()
        if (query.isNotEmpty()) {
            loadStation(query)
        }
    }

    fun loadStation(icaoOrQuery: String, silentRefresh: Boolean = false) {
        val trimmed = icaoOrQuery.trim().uppercase()
        if (trimmed.isEmpty()) return

        voiceSpeaker.stop()
        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    searchQuery = trimmed,
                    isLoading = !silentRefresh && it.activeMetar == null,
                    isRefreshing = silentRefresh || it.activeMetar != null,
                    errorBanner = null,
                    selectedTokenIndex = null,
                )
            }

            when (val result = repository.fetchStationDeck(trimmed)) {
                is FetchResult.Success -> {
                    val bundle = result.data
                    prefsRepository.setLastSelectedIcao(bundle.metar.icaoId)
                    applyBundle(bundle.metar, bundle.taf, bundle.airport, errorBanner = null)
                }
                is FetchResult.Failure -> {
                    val fallback = result.cachedFallback
                    if (fallback != null) {
                        applyBundle(fallback.metar, fallback.taf, fallback.airport, errorBanner = result.message)
                    } else {
                        _uiState.update {
                            it.copy(
                                isLoading = false,
                                isRefreshing = false,
                                errorBanner = result.message,
                            )
                        }
                    }
                }
            }
        }
    }

    fun refreshActiveStation() {
        val current = _uiState.value.activeMetar?.icaoId ?: return
        loadStation(current, silentRefresh = true)
    }

    fun selectToken(index: Int) {
        _uiState.update { state ->
            val next = if (state.selectedTokenIndex == index) null else index
            state.copy(selectedTokenIndex = next)
        }
    }

    fun selectRunway(runwayEnd: RunwayEnd) {
        _uiState.update {
            it.copy(
                selectedRunwayId = runwayEnd.id,
                selectedRunwayHeadingDeg = runwayEnd.headingDeg,
            )
        }
    }

    fun setCustomRunwayHeading(headingDeg: Int) {
        val snapped = ((headingDeg + 5) / 10) * 10
        val normalized = if (snapped <= 0) 360 else snapped.coerceIn(10, 360)
        _uiState.update {
            it.copy(
                selectedRunwayId = null,
                selectedRunwayHeadingDeg = normalized,
            )
        }
    }

    fun toggleFavoriteActive() {
        val metar = _uiState.value.activeMetar ?: return
        viewModelScope.launch {
            repository.toggleFavorite(metar)
        }
    }

    fun removeFavorite(icaoId: String) {
        viewModelScope.launch {
            repository.removeFavorite(icaoId)
        }
    }

    fun removeRecent(icaoId: String) {
        viewModelScope.launch {
            repository.removeRecent(icaoId)
        }
    }

    fun toggleVoiceMetar() {
        val currentVoice = voiceState.value
        if (currentVoice.isSpeaking && currentVoice.activeSource == VoiceSource.METAR) {
            voiceSpeaker.stop()
            return
        }
        val metar = _uiState.value.activeMetar ?: return
        val prefs = preferences.value
        val script = VoiceScriptBuilder.buildMetarScript(metar, prefs)
        voiceSpeaker.speak(script, VoiceSource.METAR, prefs.speechRate)
    }

    fun toggleVoiceTaf() {
        val currentVoice = voiceState.value
        if (currentVoice.isSpeaking && currentVoice.activeSource == VoiceSource.TAF) {
            voiceSpeaker.stop()
            return
        }
        val taf = _uiState.value.activeTaf ?: return
        val stationName = _uiState.value.activeMetar?.stationName ?: taf.icaoId
        val prefs = preferences.value
        val script = VoiceScriptBuilder.buildTafScript(taf, stationName, prefs)
        voiceSpeaker.speak(script, VoiceSource.TAF, prefs.speechRate)
    }

    fun stopVoice() {
        voiceSpeaker.stop()
    }

    fun scanNearbyAirports() {
        viewModelScope.launch {
            _uiState.update { it.copy(isScanningNearby = true, nearbyError = null) }
            val coords = locationProvider.getCoarseLocation()
            if (coords == null) {
                _uiState.update {
                    it.copy(
                        isScanningNearby = false,
                        nearbyError = "Couldn't read device location right now. Make sure location services are enabled, or search by ICAO code.",
                    )
                }
                return@launch
            }
            when (val result = repository.fetchNearbyStations(coords.latitude, coords.longitude)) {
                is FetchResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isScanningNearby = false,
                            nearbyStations = result.data,
                            nearbyError = null,
                        )
                    }
                }
                is FetchResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isScanningNearby = false,
                            nearbyError = result.message,
                        )
                    }
                }
            }
        }
    }

    fun reportLocationPermissionDenied() {
        _uiState.update {
            it.copy(
                isScanningNearby = false,
                nearbyError = "Location permission wasn't granted. You can still search any airport worldwide by ICAO code above.",
            )
        }
    }

    fun setTempUnit(unit: TempUnit) {
        viewModelScope.launch { prefsRepository.setTempUnit(unit) }
    }

    fun setWindUnit(unit: WindUnit) {
        viewModelScope.launch { prefsRepository.setWindUnit(unit) }
    }

    fun setPressureUnit(unit: PressureUnit) {
        viewModelScope.launch { prefsRepository.setPressureUnit(unit) }
    }

    fun setVoiceStyle(style: VoiceStyle) {
        viewModelScope.launch {
            prefsRepository.setVoiceStyle(style)
            val voice = voiceState.value
            if (voice.isSpeaking && voice.activeSource == VoiceSource.METAR) {
                val metar = _uiState.value.activeMetar ?: return@launch
                val updated = preferences.value.copy(voiceStyle = style)
                voiceSpeaker.speak(VoiceScriptBuilder.buildMetarScript(metar, updated), VoiceSource.METAR, updated.speechRate)
            }
        }
    }

    fun setSpeechRate(rate: Float) {
        viewModelScope.launch {
            prefsRepository.setSpeechRate(rate)
        }
    }

    private fun applyBundle(
        metar: DecodedMetar,
        taf: DecodedTaf?,
        airport: AirportInfo?,
        errorBanner: String?,
    ) {
        val defaultRunway = pickBestHeadwindRunway(metar, airport?.runwayEnds.orEmpty())
        _uiState.update {
            it.copy(
                searchQuery = metar.icaoId,
                activeMetar = metar,
                activeTaf = taf,
                activeAirport = airport,
                isLoading = false,
                isRefreshing = false,
                errorBanner = errorBanner,
                selectedTokenIndex = null,
                selectedRunwayId = defaultRunway?.id,
                selectedRunwayHeadingDeg = defaultRunway?.headingDeg ?: (metar.windDirDeg?.let { d ->
                    val snapped = ((d + 5) / 10) * 10
                    if (snapped <= 0) 360 else snapped.coerceIn(10, 360)
                } ?: 360),
            )
        }
    }

    private fun pickBestHeadwindRunway(metar: DecodedMetar, runways: List<RunwayEnd>): RunwayEnd? {
        if (runways.isEmpty()) return null
        val windDir = metar.windDirDeg ?: return runways.first()
        return runways.minByOrNull { rwy ->
            val diff = kotlin.math.abs(((windDir - rwy.headingDeg + 540) % 360) - 180)
            diff
        }
    }

    override fun onCleared() {
        super.onCleared()
        voiceSpeaker.shutdown()
    }
}
