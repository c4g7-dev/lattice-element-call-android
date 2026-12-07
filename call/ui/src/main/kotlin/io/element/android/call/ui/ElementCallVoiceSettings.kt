/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import io.element.android.call.api.ElementCallInputMode
import io.element.android.call.api.ElementCallNoiseSuppression
import io.element.android.call.api.ElementCallPushToTalkKey
import io.element.android.call.api.ElementCallVoiceInput
import io.element.android.call.api.rtc.MatrixRtcVoiceMeter
import io.element.android.call.ui.preview.ElementCallPreview
import io.element.android.call.ui.preview.PreviewsDayNight
import io.element.android.call.ui.theme.ElementCallTheme
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.math.roundToInt

/**
 * Lattice: the voice settings of the Preferences sheet, the desktop's (`element-call/src/settings/VoiceSettings.tsx`): input
 * mode; for voice activity the sensitivity, automatic or set on the level meter; for push to talk the volume key, the release
 * delay and the sounds; then noise suppression. Echo cancellation and gain control are in Developer options, as there.
 */
@Composable
internal fun ElementCallVoiceSettings(
    input: ElementCallVoiceInput,
    voiceMeter: Flow<MatrixRtcVoiceMeter?>,
    onChange: (ElementCallVoiceInput) -> Unit,
) {
    val modeLabels = mapOf(
        ElementCallInputMode.VOICE_ACTIVITY to stringResource(R.string.element_call_preferences_voice_activity),
        ElementCallInputMode.PUSH_TO_TALK to stringResource(R.string.element_call_preferences_push_to_talk),
    )
    ElementCallSettingsChoices(
        title = stringResource(R.string.element_call_preferences_input_mode),
        options = ElementCallInputMode.entries.toImmutableList(),
        selected = input.mode,
        label = modeLabels::getValue,
        description = stringResource(R.string.element_call_preferences_input_mode_description),
        testTag = ElementCallTestTags::preferencesInputMode,
        onSelect = { onChange(input.copy(mode = it)) },
    )
    when (input.mode) {
        ElementCallInputMode.VOICE_ACTIVITY -> InputSensitivitySettings(input = input, voiceMeter = voiceMeter, onChange = onChange)
        ElementCallInputMode.PUSH_TO_TALK -> PushToTalkSettings(input = input, onChange = onChange)
    }
    val noiseSuppressionLabels = mapOf(
        ElementCallNoiseSuppression.OFF to stringResource(R.string.element_call_preferences_noise_suppression_off),
        ElementCallNoiseSuppression.STANDARD to stringResource(R.string.element_call_preferences_noise_suppression_standard),
    )
    ElementCallSettingsChoices(
        title = stringResource(R.string.element_call_preferences_noise_suppression),
        options = ElementCallNoiseSuppression.entries.toImmutableList(),
        selected = input.noiseSuppression,
        label = noiseSuppressionLabels::getValue,
        description = stringResource(R.string.element_call_preferences_noise_suppression_description),
        testTag = ElementCallTestTags::preferencesNoiseSuppression,
        onSelect = { onChange(input.copy(noiseSuppression = it)) },
    )
}

/** Lattice: echo cancellation and gain control, for Developer options, as the desktop's Developer tab has them. */
@Composable
internal fun ElementCallInputProcessingSettings(input: ElementCallVoiceInput, onChange: (ElementCallVoiceInput) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ElementCallSettingsSection(title = stringResource(R.string.element_call_developer_options_microphone)) {
            ElementCallSettingsToggle(
                title = stringResource(R.string.element_call_developer_options_echo_cancellation),
                description = null,
                checked = input.isEchoCancellationEnabled,
                onCheckedChange = { onChange(input.copy(isEchoCancellationEnabled = it)) },
                testTag = ElementCallTestTags.DEVELOPER_OPTIONS_ECHO_CANCELLATION,
            )
            SettingsDivider()
            ElementCallSettingsToggle(
                title = stringResource(R.string.element_call_developer_options_auto_gain_control),
                description = null,
                checked = input.isAutoGainControlEnabled,
                onCheckedChange = { onChange(input.copy(isAutoGainControlEnabled = it)) },
                testTag = ElementCallTestTags.DEVELOPER_OPTIONS_AUTO_GAIN_CONTROL,
            )
        }
        SettingsHint(stringResource(R.string.element_call_developer_options_input_processing_description))
    }
}

@Composable
private fun InputSensitivitySettings(
    input: ElementCallVoiceInput,
    voiceMeter: Flow<MatrixRtcVoiceMeter?>,
    onChange: (ElementCallVoiceInput) -> Unit,
) {
    // Collected only while shown: outside a call, collecting is what opens the microphone for it.
    val reading by voiceMeter.collectAsState(initial = null)
    var dragged by remember { mutableStateOf<Float?>(null) }
    val shownThreshold = if (input.isSensitivityAutomatic) reading?.thresholdDb else dragged ?: input.sensitivityDb.toFloat()
    ElementCallSettingsSection(stringResource(R.string.element_call_preferences_input_sensitivity)) {
        ElementCallSettingsToggle(
            title = stringResource(R.string.element_call_preferences_auto_sensitivity),
            description = stringResource(R.string.element_call_preferences_auto_sensitivity_description),
            checked = input.isSensitivityAutomatic,
            onCheckedChange = { onChange(input.copy(isSensitivityAutomatic = it)) },
            testTag = ElementCallTestTags.PREFERENCES_AUTO_SENSITIVITY,
        )
        SettingsDivider()
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (input.isSensitivityAutomatic) {
                VoiceLevelMeter(reading = reading, thresholdDb = shownThreshold)
            } else {
                // As wide as the slider under it, so that the line stands over the slider's thumb.
                Row {
                    VoiceLevelMeter(reading = reading, thresholdDb = shownThreshold, modifier = Modifier.weight(1f))
                    Spacer(modifier = Modifier.width(VALUE_LABEL_GAP + VALUE_LABEL_WIDTH))
                }
            }
            if (!input.isSensitivityAutomatic) {
                val sliderDescription = stringResource(R.string.element_call_preferences_input_sensitivity)
                val value = dragged ?: input.sensitivityDb.toFloat()
                SettingsSlider(
                    value = value,
                    range = ElementCallVoiceInput.MIN_SENSITIVITY_DB.toFloat()..ElementCallVoiceInput.MAX_SENSITIVITY_DB.toFloat(),
                    steps = ElementCallVoiceInput.MAX_SENSITIVITY_DB - ElementCallVoiceInput.MIN_SENSITIVITY_DB - 1,
                    valueLabel = stringResource(R.string.element_call_preferences_decibels, value.roundToInt()),
                    contentDescription = sliderDescription,
                    testTag = ElementCallTestTags.PREFERENCES_SENSITIVITY,
                    onDrag = { dragged = it },
                    onRelease = {
                        dragged?.let { onChange(input.copy(sensitivityDb = it.roundToInt())) }
                        dragged = null
                    },
                )
            }
            Text(
                text = stringResource(
                    when {
                        !input.isSensitivityAutomatic -> R.string.element_call_preferences_manual_sensitivity_description
                        reading == null -> R.string.element_call_preferences_meter_unavailable
                        else -> R.string.element_call_preferences_meter_description
                    }
                ),
                style = ElementCallTheme.typography.bodyMdRegular,
                color = ElementCallTheme.colors.textSecondary,
            )
        }
    }
}

@Composable
private fun PushToTalkSettings(input: ElementCallVoiceInput, onChange: (ElementCallVoiceInput) -> Unit) {
    val keyLabels = mapOf(
        ElementCallPushToTalkKey.NONE to stringResource(R.string.element_call_preferences_push_to_talk_key_none),
        ElementCallPushToTalkKey.VOLUME_UP to stringResource(R.string.element_call_preferences_push_to_talk_key_volume_up),
        ElementCallPushToTalkKey.VOLUME_DOWN to stringResource(R.string.element_call_preferences_push_to_talk_key_volume_down),
    )
    ElementCallSettingsChoices(
        title = stringResource(R.string.element_call_preferences_push_to_talk_key),
        options = ElementCallPushToTalkKey.entries.toImmutableList(),
        selected = input.pushToTalkKey,
        label = keyLabels::getValue,
        description = stringResource(R.string.element_call_preferences_push_to_talk_key_description),
        testTag = ElementCallTestTags::preferencesPushToTalkKey,
        onSelect = { onChange(input.copy(pushToTalkKey = it)) },
    )
    var dragged by remember { mutableStateOf<Float?>(null) }
    ElementCallSettingsSection(stringResource(R.string.element_call_preferences_release_delay)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val value = dragged ?: input.pushToTalkReleaseDelayMs.toFloat()
            SettingsSlider(
                value = value,
                range = 0f..ElementCallVoiceInput.MAX_RELEASE_DELAY_MS.toFloat(),
                steps = ElementCallVoiceInput.MAX_RELEASE_DELAY_MS / ElementCallVoiceInput.RELEASE_DELAY_STEP_MS - 1,
                valueLabel = stringResource(R.string.element_call_preferences_milliseconds, value.roundToInt()),
                contentDescription = stringResource(R.string.element_call_preferences_release_delay),
                testTag = ElementCallTestTags.PREFERENCES_RELEASE_DELAY,
                onDrag = { dragged = it },
                onRelease = {
                    dragged?.let { onChange(input.copy(pushToTalkReleaseDelayMs = it.roundToInt())) }
                    dragged = null
                },
            )
            Text(
                text = stringResource(R.string.element_call_preferences_release_delay_description),
                style = ElementCallTheme.typography.bodyMdRegular,
                color = ElementCallTheme.colors.textSecondary,
            )
        }
        SettingsDivider()
        ElementCallSettingsToggle(
            title = stringResource(R.string.element_call_preferences_push_to_talk_sounds),
            description = null,
            checked = input.playsPushToTalkSounds,
            onCheckedChange = { onChange(input.copy(playsPushToTalkSounds = it)) },
            testTag = ElementCallTestTags.PREFERENCES_PUSH_TO_TALK_SOUNDS,
        )
    }
}

/**
 * Lattice: the microphone's level from -100 dB at the start to 0 dB at the end, green while the voice goes through, and the
 * threshold on it as a line: the desktop's `LevelMeter`. Grey and empty with no reading.
 */
@Composable
internal fun VoiceLevelMeter(reading: MatrixRtcVoiceMeter?, thresholdDb: Float?, modifier: Modifier = Modifier) {
    val levelDb = reading?.levelDb ?: ElementCallVoiceInput.MIN_SENSITIVITY_DB.toFloat()
    // Eased as the desktop's bar is, over about one reading.
    val eased by animateFloatAsState(
        targetValue = meterFraction(levelDb),
        animationSpec = tween(durationMillis = METER_EASE_MS, easing = LinearEasing),
        label = "voiceLevel",
    )
    // A preview has no frames to ease over, so it shows the reading itself.
    val fraction = if (LocalInspectionMode.current) meterFraction(levelDb) else eased
    val colors = ElementCallTheme.colors
    val levelColor = if (reading?.isOpen == true) colors.iconAccent else colors.iconSecondary
    val description = stringResource(R.string.element_call_preferences_level)
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(METER_HEIGHT + METER_LINE_OVERHANG * 2)
            .semantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = levelDb.coerceIn(ElementCallVoiceInput.MIN_SENSITIVITY_DB.toFloat(), ElementCallVoiceInput.MAX_SENSITIVITY_DB.toFloat()),
                    range = ElementCallVoiceInput.MIN_SENSITIVITY_DB.toFloat()..ElementCallVoiceInput.MAX_SENSITIVITY_DB.toFloat(),
                )
            }
            .testTag(ElementCallTestTags.PREFERENCES_VOICE_METER),
    ) {
        val barHeight = METER_HEIGHT.toPx()
        val top = METER_LINE_OVERHANG.toPx()
        val radius = CornerRadius(barHeight / 2)
        drawRoundRect(color = colors.bgSubtlePrimary, topLeft = Offset(0f, top), size = Size(size.width, barHeight), cornerRadius = radius)
        if (fraction > 0f) {
            drawRoundRect(color = levelColor, topLeft = Offset(0f, top), size = Size(size.width * fraction, barHeight), cornerRadius = radius)
        }
        if (thresholdDb != null) {
            val lineWidth = METER_LINE_WIDTH.toPx()
            val x = (size.width * meterFraction(thresholdDb)).coerceIn(lineWidth / 2, size.width - lineWidth / 2)
            drawRect(color = colors.textPrimary, topLeft = Offset(x - lineWidth / 2, 0f), size = Size(lineWidth, size.height))
        }
    }
}

/** Lattice: where a level sits on the meter, -100 dB at 0 to 0 dB at 1: the desktop's `meterPercent`. */
internal fun meterFraction(db: Float): Float {
    val min = ElementCallVoiceInput.MIN_SENSITIVITY_DB.toFloat()
    val max = ElementCallVoiceInput.MAX_SENSITIVITY_DB.toFloat()
    if (!db.isFinite()) return 0f
    return ((db - min) / (max - min)).coerceIn(0f, 1f)
}

@Composable
private fun SettingsSlider(
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    valueLabel: String,
    contentDescription: String,
    testTag: String,
    onDrag: (Float) -> Unit,
    onRelease: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(VALUE_LABEL_GAP)) {
        Slider(
            value = value,
            onValueChange = onDrag,
            onValueChangeFinished = onRelease,
            valueRange = range,
            steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = ElementCallTheme.colors.textPrimary,
                activeTrackColor = ElementCallTheme.colors.textPrimary,
                inactiveTrackColor = ElementCallTheme.colors.borderControl,
                // A hundred steps would draw a hundred dots.
                activeTickColor = Color.Transparent,
                inactiveTickColor = Color.Transparent,
            ),
            modifier = Modifier
                .weight(1f)
                .semantics { this.contentDescription = contentDescription }
                .testTag(testTag),
        )
        Text(
            text = valueLabel,
            style = ElementCallTheme.typography.bodySmMedium,
            color = ElementCallTheme.colors.textSecondary,
            textAlign = TextAlign.End,
            modifier = Modifier.width(VALUE_LABEL_WIDTH),
        )
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(color = ElementCallTheme.colors.borderControl, modifier = Modifier.padding(horizontal = 16.dp))
}

@Composable
private fun SettingsHint(text: String) {
    Text(
        text = text,
        style = ElementCallTheme.typography.bodyMdRegular,
        color = ElementCallTheme.colors.textSecondary,
        modifier = Modifier.padding(horizontal = 16.dp),
    )
}

private val METER_HEIGHT = 8.dp
private val METER_LINE_OVERHANG = 2.dp
private val METER_LINE_WIDTH = 2.dp
private val VALUE_LABEL_WIDTH = 64.dp
private val VALUE_LABEL_GAP = 12.dp
private const val METER_EASE_MS = 60

@PreviewsDayNight
@Composable
internal fun VoiceLevelMeterPreview(@PreviewParameter(VoiceMeterReadingPreviewParam::class) reading: VoiceMeterReading) = ElementCallPreview {
    VoiceLevelMeter(
        reading = reading.meter,
        thresholdDb = reading.thresholdDb,
        modifier = Modifier.background(ElementCallTheme.colors.bgSubtleSecondary).padding(16.dp),
    )
}

/** Lattice: a reading of the meter with the threshold it is shown against, for its previews. */
internal data class VoiceMeterReading(val meter: MatrixRtcVoiceMeter?, val thresholdDb: Float?)

internal open class VoiceMeterReadingPreviewParam : PreviewParameterProvider<VoiceMeterReading> {
    override val values: Sequence<VoiceMeterReading>
        get() = sequenceOf(
            // Heard: green past the line.
            VoiceMeterReading(aVoiceMeter(), thresholdDb = -48f),
            // The room's noise, under the line: grey.
            VoiceMeterReading(aVoiceMeter(levelDb = -63f, isOpen = false), thresholdDb = -48f),
            // No microphone to read: empty, and no line while automatic.
            VoiceMeterReading(null, thresholdDb = null),
        )
}

// The section on its own, with the meter reading a voice, as the Preferences sheet shows it.
@PreviewsDayNight
@Composable
internal fun ElementCallVoiceSettingsPreview(@PreviewParameter(ElementCallVoiceInputPreviewParam::class) input: ElementCallVoiceInput) =
    ElementCallPreview {
        Column(
            modifier = Modifier.background(ElementCallTheme.colors.bgSubtlePrimary).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ElementCallVoiceSettings(input = input, voiceMeter = remember { flowOf(aVoiceMeter()) }, onChange = {})
        }
    }

internal open class ElementCallVoiceInputPreviewParam : PreviewParameterProvider<ElementCallVoiceInput> {
    override val values: Sequence<ElementCallVoiceInput>
        get() = sequenceOf(
            // The defaults: voice activity, automatic, the line where the noise puts it.
            ElementCallVoiceInput.DEFAULT,
            // Set by hand, with the slider, and no noise suppression.
            ElementCallVoiceInput.DEFAULT.copy(isSensitivityAutomatic = false, sensitivityDb = -40, noiseSuppression = ElementCallNoiseSuppression.OFF),
            // Push to talk on volume down, let go of at once, silently.
            ElementCallVoiceInput.DEFAULT.copy(
                mode = ElementCallInputMode.PUSH_TO_TALK,
                pushToTalkKey = ElementCallPushToTalkKey.VOLUME_DOWN,
                pushToTalkReleaseDelayMs = 0,
                playsPushToTalkSounds = false,
            ),
        )
}
