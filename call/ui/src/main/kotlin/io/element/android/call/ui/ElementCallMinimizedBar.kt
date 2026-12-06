/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import io.element.android.call.api.ElementCallConnection
import io.element.android.call.api.ElementCallSnapshot
import io.element.android.call.ui.preview.ElementCallPreview
import io.element.android.call.ui.preview.PreviewsDayNight
import io.element.android.call.ui.theme.ElementCallTheme

/**
 * The call, docked above the app while the user gets on with something else.
 *
 * This is the shape the Element Call WebView could never take. A WebView call is a fullscreen thing
 * in its own task, so "shrink to a strip above the room header and keep the audio running" is not a
 * layout problem there, it is an architectural one - which is why the minimized design was never
 * built. Here it is only a different rendering of [ElementCallSnapshot].
 *
 * Always dark, matching the call screen it minimizes from, regardless of the app's theme.
 *
 * Lattice: `onToggleDeafen` puts deafen beside the microphone, as the desktop's user panel has them while in a call; null
 * leaves the button out. `onToggleCamera` and `onToggleScreenShare` put the camera and the screen share before hang-up, so
 * neither needs the call screen opened; null leaves them out, and the share is left out of a call that cannot share.
 */
@Composable
fun ElementCallMinimizedBar(
    call: ElementCallSnapshot,
    onToggleMicrophone: () -> Unit,
    onHangUp: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onToggleDeafen: (() -> Unit)? = null,
    onToggleCamera: (() -> Unit)? = null,
    onToggleScreenShare: (() -> Unit)? = null,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = ElementCallTheme.colors.barBackground,
    ) {
        Row(
            modifier = Modifier
                .clickable(onClick = onClick)
                .statusBarsPadding()
                .fillMaxWidth()
                .height(MINIMIZED_CALL_BAR_HEIGHT)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            // Lattice: 8dp rather than 12dp, so five buttons leave the room's name room on the narrowest phone.
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MicrophoneButton(call = call, onClick = onToggleMicrophone)
            if (onToggleDeafen != null) {
                DeafenButton(isDeafened = call.isDeafened, onClick = onToggleDeafen)
            }

            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = call.roomName.orEmpty(),
                    style = ElementCallTheme.typography.bodyMdMedium,
                    color = ElementCallTheme.colors.onOverlay,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    // Sharing a screen is the one thing about a call you can forget you are doing,
                    // and minimizing is how you get there - you shrink the call precisely so you can
                    // go and show something. The full banner does not fit in a 56dp strip, so the
                    // icon carries it next to the duration.
                    // In the duration's place while anything is interrupted: the line has room for one, and an outage is the
                    // more useful (034 R37). A tap still restores the call; the list lives on the call screen.
                    val isInterrupted = call.isInterrupted
                    if (isInterrupted) {
                        Icon(
                            imageVector = ElementCallTheme.icons.interruptions,
                            contentDescription = null,
                            tint = ElementCallTheme.colors.onOverlay.copy(alpha = 0.7f),
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    if (call.isScreenSharing) {
                        Icon(
                            imageVector = ElementCallTheme.icons.shareScreenActive,
                            contentDescription = stringResource(R.string.element_call_sharing_your_screen),
                            tint = ElementCallTheme.colors.sharingAccent,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    Text(
                        text = call.subtitle(),
                        style = ElementCallTheme.typography.bodySmRegular,
                        color = ElementCallTheme.colors.onOverlay.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            if (onToggleCamera != null) {
                CameraButton(call = call, onClick = onToggleCamera)
            }
            if (onToggleScreenShare != null && call.isScreenShareAvailable) {
                ScreenShareButton(call = call, onClick = onToggleScreenShare)
            }
            CircularCallButton(
                onClick = onHangUp,
                background = ElementCallTheme.colors.hangUp,
                contentDescription = stringResource(R.string.element_call_a11y_hang_up),
            ) {
                Icon(
                    imageVector = ElementCallTheme.icons.endCall,
                    contentDescription = null,
                    tint = ElementCallTheme.colors.onOverlay,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/** Lattice: deafen, drawn as the microphone beside it is; the label is what a tap does, the state says that it is on. */
@Composable
private fun DeafenButton(isDeafened: Boolean, onClick: () -> Unit) {
    val deafenedState = stringResource(R.string.element_call_a11y_deafened_state)
    CircularCallButton(
        onClick = onClick,
        background = ElementCallTheme.colors.controlActiveBackground,
        contentDescription = stringResource(if (isDeafened) R.string.element_call_a11y_undeafen else R.string.element_call_a11y_deafen),
        stateDescription = deafenedState.takeIf { isDeafened },
        modifier = Modifier.testTag(ElementCallTestTags.MINIMIZED_DEAFEN),
    ) {
        Icon(
            imageVector = if (isDeafened) ElementCallTheme.icons.deafenOn else ElementCallTheme.icons.deafenOff,
            contentDescription = null,
            tint = ElementCallTheme.colors.controlActiveContent,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** Lattice: the microphone in the call screen's four states, with the camera's badge where it cannot be heard. */
@Composable
private fun MicrophoneButton(call: ElementCallSnapshot, onClick: () -> Unit) {
    val microphoneState = call.microphoneState()
    CircularCallButton(
        onClick = onClick,
        background = ElementCallTheme.colors.controlActiveBackground,
        contentDescription = stringResource(microphoneState.contentDescription()),
        modifier = Modifier.testTag(ElementCallTestTags.MINIMIZED_MICROPHONE),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = if (microphoneState == ElementCallMicrophoneState.MUTED) {
                    ElementCallTheme.icons.microphoneOff
                } else {
                    ElementCallTheme.icons.microphoneOn
                },
                contentDescription = null,
                tint = ElementCallTheme.colors.controlActiveContent.copy(alpha = if (microphoneState.isUnavailable) UNAVAILABLE_ALPHA else 1f),
                modifier = Modifier.size(20.dp),
            )
            if (microphoneState.isUnavailable) UnavailableBadge(Modifier.align(Alignment.BottomEnd).offset(x = 5.dp, y = 5.dp))
        }
    }
}

/**
 * Lattice: the camera in the call screen's four states: a blocked camera's tap asks again, one that is not there does nothing,
 * and both carry the no-entry badge.
 */
@Composable
private fun CameraButton(call: ElementCallSnapshot, onClick: () -> Unit) {
    val cameraState = call.cameraState()
    val isUnavailable = cameraState == ElementCallCameraState.BLOCKED || cameraState == ElementCallCameraState.NO_DEVICE
    CircularCallButton(
        onClick = onClick,
        background = ElementCallTheme.colors.controlActiveBackground,
        contentDescription = stringResource(
            when (cameraState) {
                ElementCallCameraState.ON -> R.string.element_call_a11y_turn_camera_off
                ElementCallCameraState.OFF -> R.string.element_call_a11y_turn_camera_on
                ElementCallCameraState.BLOCKED -> R.string.element_call_a11y_camera_blocked
                ElementCallCameraState.NO_DEVICE -> R.string.element_call_a11y_camera_no_device
            }
        ),
        modifier = Modifier.testTag(ElementCallTestTags.MINIMIZED_CAMERA),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = if (cameraState == ElementCallCameraState.OFF) ElementCallTheme.icons.cameraOff else ElementCallTheme.icons.cameraOn,
                contentDescription = null,
                tint = ElementCallTheme.colors.controlActiveContent.copy(alpha = if (isUnavailable) UNAVAILABLE_ALPHA else 1f),
                modifier = Modifier.size(20.dp),
            )
            if (isUnavailable) UnavailableBadge(Modifier.align(Alignment.BottomEnd).offset(x = 5.dp, y = 5.dp))
        }
    }
}

/** Lattice: the screen share, as the call screen's bar has it: its label is what a tap does, and it reads faint while it cannot start. */
@Composable
private fun ScreenShareButton(call: ElementCallSnapshot, onClick: () -> Unit) {
    val isEnabled = call.isScreenSharing || call.canStartScreenShare
    CircularCallButton(
        onClick = onClick,
        background = ElementCallTheme.colors.controlActiveBackground,
        contentDescription = stringResource(
            if (call.isScreenSharing) R.string.element_call_a11y_stop_screen_share else R.string.element_call_a11y_start_screen_share
        ),
        enabled = isEnabled,
        modifier = Modifier.testTag(ElementCallTestTags.MINIMIZED_SCREEN_SHARE),
    ) {
        Icon(
            imageVector = if (call.isScreenSharing) ElementCallTheme.icons.shareScreenActive else ElementCallTheme.icons.shareScreen,
            contentDescription = null,
            tint = if (call.isScreenSharing) {
                ElementCallTheme.colors.sharingAccent
            } else {
                ElementCallTheme.colors.controlActiveContent.copy(alpha = if (isEnabled) 1f else UNAVAILABLE_ALPHA)
            },
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun CircularCallButton(
    onClick: () -> Unit,
    background: Color,
    contentDescription: String,
    modifier: Modifier = Modifier,
    stateDescription: String? = null,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val unavailable = stringResource(R.string.element_call_a11y_unavailable)
    Row(
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(background)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics {
                this.contentDescription = contentDescription
                when {
                    stateDescription != null -> this.stateDescription = stateDescription
                    !enabled -> this.stateDescription = unavailable
                }
            },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content()
    }
}

/**
 * The line under the room name: how the call is doing, or how long it has been running.
 *
 * A duration is only shown once there is one to show. Before media connects the interesting thing is
 * the state, and a timer started at zero would claim a call was up while it was still joining.
 */
@Composable
private fun ElementCallSnapshot.subtitle(): String = when (val connection = connection) {
    ElementCallConnection.RequestingPermission,
    ElementCallConnection.Joining,
    ElementCallConnection.ConnectingMedia -> stringResource(R.string.element_call_connecting)
    is ElementCallConnection.Calling -> stringResource(R.string.element_call_calling)
    is ElementCallConnection.Failed -> connection.failure.title()
    is ElementCallConnection.RingNotSent -> stringResource(R.string.element_call_ring_not_sent)
    ElementCallConnection.Ended -> stringResource(R.string.element_call_call_ended)
    ElementCallConnection.Connected -> if (isInterrupted) stringResource(R.string.element_call_interruptions) else rememberCallDuration(connectedAtElapsedMs)
}

/** Over a live call only: a failed or ended one says that instead. */
private val ElementCallSnapshot.isInterrupted: Boolean
    get() = connection == ElementCallConnection.Connected && interruptions.isNotEmpty()

private const val UNAVAILABLE_ALPHA = 0.4f

/** Read by the host so content below can consume exactly the space the bar takes. */
internal val MINIMIZED_CALL_BAR_HEIGHT = 56.dp

@PreviewsDayNight
@Composable
internal fun ElementCallMinimizedBarPreview(@PreviewParameter(ElementCallSnapshotPreviewParam::class) call: ElementCallSnapshot) = ElementCallPreview {
    ElementCallMinimizedBar(
        call = call,
        onToggleMicrophone = {},
        onHangUp = {},
        onClick = {},
        onToggleDeafen = {},
        onToggleCamera = {},
        onToggleScreenShare = {},
    )
}
