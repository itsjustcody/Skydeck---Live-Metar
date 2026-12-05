package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.PressureUnit
import com.example.model.TempUnit
import com.example.model.UserPreferences
import com.example.model.VoiceStyle
import com.example.model.WindUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.skyDeckDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "skydeck_prefs",
)

class UserPreferencesRepository(private val context: Context) {
    private object Keys {
        val TEMP_UNIT = stringPreferencesKey("temp_unit")
        val WIND_UNIT = stringPreferencesKey("wind_unit")
        val PRESSURE_UNIT = stringPreferencesKey("pressure_unit")
        val VOICE_STYLE = stringPreferencesKey("voice_style")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val LAST_ICAO = stringPreferencesKey("last_selected_icao")
    }

    val preferencesFlow: Flow<UserPreferences> = context.skyDeckDataStore.data.map { prefs ->
        UserPreferences(
            tempUnit = prefs[Keys.TEMP_UNIT]?.let { runCatching { TempUnit.valueOf(it) }.getOrNull() }
                ?: TempUnit.FAHRENHEIT,
            windUnit = prefs[Keys.WIND_UNIT]?.let { runCatching { WindUnit.valueOf(it) }.getOrNull() }
                ?: WindUnit.KNOTS,
            pressureUnit = prefs[Keys.PRESSURE_UNIT]?.let { runCatching { PressureUnit.valueOf(it) }.getOrNull() }
                ?: PressureUnit.INHG,
            voiceStyle = prefs[Keys.VOICE_STYLE]?.let { runCatching { VoiceStyle.valueOf(it) }.getOrNull() }
                ?: VoiceStyle.PLAIN_ENGLISH,
            speechRate = prefs[Keys.SPEECH_RATE] ?: 1.0f,
            lastSelectedIcao = prefs[Keys.LAST_ICAO],
        )
    }

    suspend fun setTempUnit(unit: TempUnit) {
        context.skyDeckDataStore.edit { it[Keys.TEMP_UNIT] = unit.name }
    }

    suspend fun setWindUnit(unit: WindUnit) {
        context.skyDeckDataStore.edit { it[Keys.WIND_UNIT] = unit.name }
    }

    suspend fun setPressureUnit(unit: PressureUnit) {
        context.skyDeckDataStore.edit { it[Keys.PRESSURE_UNIT] = unit.name }
    }

    suspend fun setVoiceStyle(style: VoiceStyle) {
        context.skyDeckDataStore.edit { it[Keys.VOICE_STYLE] = style.name }
    }

    suspend fun setSpeechRate(rate: Float) {
        context.skyDeckDataStore.edit { it[Keys.SPEECH_RATE] = rate.coerceIn(0.75f, 1.35f) }
    }

    suspend fun setLastSelectedIcao(icao: String) {
        context.skyDeckDataStore.edit { it[Keys.LAST_ICAO] = icao.uppercase() }
    }
}
