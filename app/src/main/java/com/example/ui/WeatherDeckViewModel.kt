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
import com.example.data.network.RunwayGeometryFetcher
import com.example.model.AirportInfo
import com.example.model.DecodedMetar
import com.example.model.DecodedTaf
import com.example.model.MapLayerMode
import com.example.model.MapRunwayGeometry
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
    val mapRunways: List<MapRunwayGeometry> = emptyList(),
    val isLoadingMapRunways: Boolean = false,
    val mapLayerMode: MapLayerMode = MapLayerMode.SATELLITE,
)

class WeatherDeckViewModel(application: Application) : AndroidViewModel(application) {

    private val moshi = AwcApiService.createMoshi()
    private val apiService = AwcApiService.create(moshi)
    private val runwayGeometryFetcher = RunwayGeometryFetcher(moshi)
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
    private var runwayMapJob: Job? = null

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

    fun setMapLayerMode(mode: MapLayerMode) {
        _uiState.update { it.copy(mapLayerMode = mode) }
    }

    fun selectRunwayByRef(ref: String) {
        val state = _uiState.value
        val parts = ref.split("/").map { it.trim().uppercase() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return

        val airportEnds = state.activeAirport?.runwayEnds.orEmpty()
        val matchingEnds = airportEnds.filter { end ->
            parts.any { it.equals(end.id, ignoreCase = true) }
        }

        if (matchingEnds.isNotEmpty()) {
            val currentIdx = matchingEnds.indexOfFirst { it.id.equals(state.selectedRunwayId, ignoreCase = true) }
            val chosen = if (currentIdx >= 0 && matchingEnds.size > 1) {
                matchingEnds[(currentIdx + 1) % matchingEnds.size]
            } else {
                val metar = state.activeMetar
                if (metar != null) pickBestHeadwindRunway(metar, matchingEnds) ?: matchingEnds.first()
                else matchingEnds.first()
            }
            selectRunway(chosen)
            return
        }

        // Fallback when runway came solely from OpenStreetMap without AWC runway list
        val currentIdx = parts.indexOfFirst { it.equals(state.selectedRunwayId, ignoreCase = true) }
        val chosenEndId = if (currentIdx >= 0 && parts.size > 1) {
            parts[(currentIdx + 1) % parts.size]
        } else {
            parts.first()
        }
        val num = chosenEndId.takeWhile { it.isDigit() }.toIntOrNull()
        val heading = if (num != null && num in 1..36) num * 10 else state.selectedRunwayHeadingDeg
        _uiState.update {
            it.copy(
                selectedRunwayId = chosenEndId,
                selectedRunwayHeadingDeg = heading,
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
        val targetLat = metar.lat ?: airport?.lat
        val targetLon = metar.lon ?: airport?.lon
        val initialRunways = if (targetLat != null && targetLon != null) {
            runwayGeometryFetcher.buildFallbackRunways(targetLat, targetLon, airport)
        } else {
            emptyList()
        }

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
                mapRunways = initialRunways,
                isLoadingMapRunways = targetLat != null && targetLon != null,
            )
        }

        runwayMapJob?.cancel()
        if (targetLat != null && targetLon != null) {
            runwayMapJob = viewModelScope.launch {
                val geometries = runwayGeometryFetcher.fetchRunwayGeometries(
                    icaoId = metar.icaoId,
                    lat = targetLat,
                    lon = targetLon,
                    airportInfo = airport,
                )
                _uiState.update { current ->
                    if (current.activeMetar?.icaoId == metar.icaoId) {
                        current.copy(
                            mapRunways = if (geometries.isNotEmpty()) geometries else current.mapRunways,
                            isLoadingMapRunways = false,
                        )
                    } else {
                        current
                    }
                }
            }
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
