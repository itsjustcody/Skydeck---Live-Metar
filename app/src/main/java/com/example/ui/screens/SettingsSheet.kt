package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.PressureUnit
import com.example.model.TempUnit
import com.example.model.UserPreferences
import com.example.model.VoiceStyle
import com.example.model.WindUnit
import com.example.ui.theme.AvionicsCyan
import com.example.ui.theme.AvionicsCyanContainer
import com.example.ui.theme.CockpitPanel
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.MidnightGlass
import com.example.ui.theme.SlateMuted

private val SPEECH_RATES = listOf(
    0.85f to "0.85x",
    1.0f to "1.0x",
    1.2f to "1.2x",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    preferences: UserPreferences,
    onDismiss: () -> Unit,
    onSelectTempUnit: (TempUnit) -> Unit,
    onSelectWindUnit: (WindUnit) -> Unit,
    onSelectPressureUnit: (PressureUnit) -> Unit,
    onSelectVoiceStyle: (VoiceStyle) -> Unit,
    onSelectSpeechRate: (Float) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MidnightGlass,
        contentColor = MaterialTheme.colorScheme.onSurface,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 20.dp)
                .testTag("settings_sheet"),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("settings_done_button"),
                ) {
                    Text(
                        text = stringResource(R.string.done),
                        style = MaterialTheme.typography.labelLarge,
                        color = AvionicsCyan,
                    )
                }
            }

            PreferenceOptionRow(
                title = stringResource(R.string.settings_temp_unit),
                options = TempUnit.entries.map { it to it.symbol },
                selected = preferences.tempUnit,
                onSelect = onSelectTempUnit,
            )

            PreferenceOptionRow(
                title = stringResource(R.string.settings_wind_unit),
                options = WindUnit.entries.map { it to it.shortLabel },
                selected = preferences.windUnit,
                onSelect = onSelectWindUnit,
            )

            PreferenceOptionRow(
                title = stringResource(R.string.settings_pressure_unit),
                options = PressureUnit.entries.map { it to it.shortLabel },
                selected = preferences.pressureUnit,
                onSelect = onSelectPressureUnit,
            )

            PreferenceOptionRow(
                title = stringResource(R.string.settings_voice_style),
                options = VoiceStyle.entries.map { it to it.label },
                selected = preferences.voiceStyle,
                onSelect = onSelectVoiceStyle,
            )

            PreferenceOptionRow(
                title = stringResource(R.string.settings_voice_speed),
                options = SPEECH_RATES,
                selected = SPEECH_RATES.minByOrNull { kotlin.math.abs(it.first - preferences.speechRate) }?.first ?: 1.0f,
                onSelect = onSelectSpeechRate,
            )

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
private fun <T> PreferenceOptionRow(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = SlateMuted,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            options.forEach { (value, label) ->
                val isSelected = value == selected
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelect(value) }
                        .testTag("setting_opt_${label.replace(" ", "_")}"),
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) AvionicsCyanContainer else CockpitPanel,
                    border = BorderStroke(
                        1.dp,
                        if (isSelected) AvionicsCyan else GlassBorder,
                    ),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (isSelected) AvionicsCyan else SlateMuted,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}
