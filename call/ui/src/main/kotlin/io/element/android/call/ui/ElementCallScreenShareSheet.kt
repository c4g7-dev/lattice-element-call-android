/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import io.element.android.call.api.rtc.MatrixRtcScreenShareOptions
import io.element.android.call.api.rtc.MatrixRtcScreenSharePreset
import io.element.android.call.ui.preview.ElementCallPreview
import io.element.android.call.ui.preview.PreviewsDayNight
import io.element.android.call.ui.theme.ElementCallTheme
import kotlinx.collections.immutable.toImmutableList

/**
 * What a share is asked before it starts: whether the phone's audio goes with it, and how sharp and how smooth the
 * picture is. The choices are kept for the next share; Start goes on to the system's capture dialog.
 *
 * Lattice: the desktop's presets come first, and the server's budget is said where it would hold the share lower. While
 * a share runs this is its Edit stream: every choice is applied to the running share at once, which viewers go on
 * watching, and the button stops it.
 */
@Composable
internal fun ElementCallScreenShareSheet(state: ElementCallScreenState) {
    val dismiss = { state.eventSink(ElementCallScreenEvent.DismissSettingsSheet) }
    ElementCallSettingsModalSheet(onDismiss = dismiss, testTag = ElementCallTestTags.SCREEN_SHARE_SHEET) {
        ElementCallScreenShareContent(state = state)
    }
}

@Composable
internal fun ElementCallScreenShareContent(
    state: ElementCallScreenState,
    modifier: Modifier = Modifier,
    /** Playback capture is Android 10's. */
    isDeviceAudioSupported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q,
) {
    val options = state.screenShare
    val isRunning = state.isScreenSharing
    val change = { changed: MatrixRtcScreenShareOptions -> state.eventSink(ElementCallScreenEvent.SetScreenShareOptions(changed)) }
    ElementCallSettingsPage(
        title = stringResource(if (isRunning) R.string.element_call_screen_share_edit_title else R.string.element_call_screen_share_options_title),
        modifier = modifier,
    ) {
        if (isRunning) {
            Text(
                text = stringResource(R.string.element_call_screen_share_edit_hint),
                style = ElementCallTheme.typography.bodyMdRegular,
                color = ElementCallTheme.colors.textSecondary,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .testTag(ElementCallTestTags.SCREEN_SHARE_EDIT_HINT),
            )
        }
        PresetChoices(options = options, onChange = change)
        ElementCallSettingsSection(title = null) {
            ElementCallSettingsToggle(
                title = stringResource(R.string.element_call_screen_share_options_audio),
                description = stringResource(
                    if (isDeviceAudioSupported) {
                        R.string.element_call_screen_share_options_audio_description
                    } else {
                        R.string.element_call_screen_share_options_audio_unsupported
                    }
                ),
                checked = options.sharesDeviceAudio && isDeviceAudioSupported,
                enabled = isDeviceAudioSupported,
                onCheckedChange = { change(options.copy(sharesDeviceAudio = it)) },
                testTag = ElementCallTestTags.SCREEN_SHARE_AUDIO,
            )
        }
        if (options.sharesDeviceAudio && isDeviceAudioSupported) {
            val bitrates = MatrixRtcScreenShareOptions.AUDIO_BITRATES.toImmutableList()
            val bitrateLabels = bitrates.associateWith {
                stringResource(R.string.element_call_screen_share_options_audio_bitrate_value, (it / KILO).toString())
            }
            ElementCallSettingsChoices(
                title = stringResource(R.string.element_call_screen_share_options_audio_bitrate),
                options = bitrates,
                selected = options.audioBitrate,
                label = bitrateLabels::getValue,
                description = stringResource(R.string.element_call_screen_share_options_audio_bitrate_description),
                testTag = ElementCallTestTags::screenShareAudioBitrate,
                onSelect = { change(options.copy(audioBitrate = it)) },
            )
        }
        val edges = MatrixRtcScreenShareOptions.MAX_EDGES.toImmutableList()
        val edgeLabels = edges.associateWith { stringResource(R.string.element_call_screen_share_options_resolution_value, it.shortEdgeOf16By9()) }
        ElementCallSettingsChoices(
            title = stringResource(R.string.element_call_screen_share_options_resolution),
            options = edges,
            selected = options.maxEdge,
            label = edgeLabels::getValue,
            description = stringResource(R.string.element_call_screen_share_options_resolution_description),
            testTag = ElementCallTestTags::screenShareMaxEdge,
            onSelect = { change(options.copy(maxEdge = it)) },
        )
        val rates = MatrixRtcScreenShareOptions.FRAME_RATES.toImmutableList()
        val rateLabels = rates.associateWith { stringResource(R.string.element_call_screen_share_options_frame_rate_value, it) }
        ElementCallSettingsChoices(
            title = stringResource(R.string.element_call_screen_share_options_frame_rate),
            options = rates,
            selected = options.framesPerSecond,
            label = rateLabels::getValue,
            description = stringResource(R.string.element_call_screen_share_options_frame_rate_description),
            testTag = ElementCallTestTags::screenShareFrameRate,
            onSelect = { change(options.copy(framesPerSecond = it)) },
        )
        state.screenShareServerLimitBps?.let { limit ->
            Text(
                text = stringResource(R.string.element_call_screen_share_options_server_limit, serverLimitMbps(limit)),
                style = ElementCallTheme.typography.bodyMdRegular,
                color = ElementCallTheme.colors.textSecondary,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .testTag(ElementCallTestTags.SCREEN_SHARE_SERVER_LIMIT),
            )
        }
        if (isRunning) {
            // Lattice: the share runs, so the sheet's button stops it, in the colour of an end.
            Button(
                onClick = { state.eventSink(ElementCallScreenEvent.ToggleScreenShare) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElementCallTheme.colors.hangUp,
                    contentColor = ElementCallTheme.colors.onOverlay,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ElementCallTestTags.SCREEN_SHARE_STOP),
            ) {
                Text(text = stringResource(R.string.element_call_screen_share_stop), style = ElementCallTheme.typography.bodyLgMedium)
            }
        } else {
            Button(
                onClick = { state.eventSink(ElementCallScreenEvent.StartScreenShare) },
                enabled = state.isScreenShareStartEnabled,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElementCallTheme.colors.textPrimary,
                    contentColor = ElementCallTheme.colors.bgSubtlePrimary,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ElementCallTestTags.SCREEN_SHARE_START),
            ) {
                Text(text = stringResource(R.string.element_call_screen_share_options_start), style = ElementCallTheme.typography.bodyLgMedium)
            }
        }
    }
}

/** Lattice: the desktop's three presets; none is ticked while the resolution and the frame rate were chosen apart. */
@Composable
private fun PresetChoices(options: MatrixRtcScreenShareOptions, onChange: (MatrixRtcScreenShareOptions) -> Unit) {
    val selected = MatrixRtcScreenSharePreset.of(options)
    val labels = mapOf(
        MatrixRtcScreenSharePreset.TEXT to stringResource(R.string.element_call_screen_share_options_preset_text),
        MatrixRtcScreenSharePreset.MOTION to stringResource(R.string.element_call_screen_share_options_preset_motion),
        MatrixRtcScreenSharePreset.LOW_BANDWIDTH to stringResource(R.string.element_call_screen_share_options_preset_low),
    )
    val descriptions = mapOf(
        MatrixRtcScreenSharePreset.TEXT to stringResource(R.string.element_call_screen_share_options_preset_text_description),
        MatrixRtcScreenSharePreset.MOTION to stringResource(R.string.element_call_screen_share_options_preset_motion_description),
        MatrixRtcScreenSharePreset.LOW_BANDWIDTH to stringResource(R.string.element_call_screen_share_options_preset_low_description),
    )
    val custom = stringResource(R.string.element_call_screen_share_options_preset_custom_description)
    ElementCallSettingsChoices<MatrixRtcScreenSharePreset?>(
        title = stringResource(R.string.element_call_screen_share_options_preset),
        options = MatrixRtcScreenSharePreset.entries.toImmutableList(),
        selected = selected,
        label = { labels[it].orEmpty() },
        description = selected?.let(descriptions::getValue) ?: custom,
        testTag = { preset -> preset?.let(ElementCallTestTags::screenSharePreset).orEmpty() },
        onSelect = { preset -> preset?.let { onChange(options.withPreset(it)) } },
    )
}

private const val KILO = 1000

/** The name a long edge goes by: 2560 is 1440p, 1920 is 1080p, 1280 is 720p. */
private fun Int.shortEdgeOf16By9(): Int = this * 9 / 16

// The sheet itself needs a real window, so its content is previewed instead, as the Preferences sheet's is.
@PreviewsDayNight
@Composable
internal fun ElementCallScreenShareContentPreview(@PreviewParameter(ScreenShareElementCallScreenStatePreviewParam::class) state: ElementCallScreenState) =
    ElementCallPreview {
        ElementCallScreenShareContent(
            state = state,
            modifier = Modifier.background(ElementCallTheme.colors.bgSubtlePrimary),
            isDeviceAudioSupported = true,
        )
    }

open class ScreenShareElementCallScreenStatePreviewParam : PreviewParameterProvider<ElementCallScreenState> {
    override val values: Sequence<ElementCallScreenState>
        get() = sequenceOf(
            anElementCallScreenState(isScreenShareAvailable = true),
            anElementCallScreenState(
                isScreenShareAvailable = true,
                screenShare = MatrixRtcScreenShareOptions(maxEdge = 1280, framesPerSecond = 15, sharesDeviceAudio = false),
            ),
            // Lattice: Motion, held lower by the server's budget.
            anElementCallScreenState(
                isScreenShareAvailable = true,
                screenShare = MatrixRtcScreenShareOptions.DEFAULT.withPreset(MatrixRtcScreenSharePreset.MOTION),
                screenShareServerLimitBps = 2_500_000,
            ),
            // Lattice: a resolution and a frame rate chosen apart, which no preset is.
            anElementCallScreenState(
                isScreenShareAvailable = true,
                screenShare = MatrixRtcScreenShareOptions(maxEdge = 1920, framesPerSecond = 30, sharesDeviceAudio = true),
            ),
            // Lattice: Edit stream, the sheet of a share that runs, held by the server for the people watching it.
            anElementCallScreenState(
                isScreenShareAvailable = true,
                isScreenSharing = true,
                screenShare = MatrixRtcScreenShareOptions.DEFAULT.withPreset(MatrixRtcScreenSharePreset.MOTION),
                screenShareServerLimitBps = 5_000_000,
            ),
        )
}
