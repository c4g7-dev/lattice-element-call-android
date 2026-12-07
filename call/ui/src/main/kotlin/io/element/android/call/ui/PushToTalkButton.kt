/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.ui

import android.content.res.Configuration
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import io.element.android.call.api.ElementCallInputMode
import io.element.android.call.api.ElementCallVoiceInput
import io.element.android.call.ui.preview.ElementCallPreview
import io.element.android.call.ui.preview.PreviewsDayNight
import io.element.android.call.ui.theme.ElementCallTheme

/** Lattice: what the hold-to-talk button says: ready, talking, or why holding it sends nothing. */
internal enum class PushToTalkButtonLook {
    READY,
    TALKING,
    MUTED,
    DEAFENED,
    ;

    companion object {
        fun of(state: ElementCallScreenState): PushToTalkButtonLook = when {
            state.isDeafened -> DEAFENED
            state.isMicrophoneMuted || state.microphoneState.isUnavailable -> MUTED
            state.isPushToTalkTransmitting -> TALKING
            else -> READY
        }
    }
}

/**
 * Lattice: push to talk's button, wide, above the control bar held upright and beside it held sideways. The voice goes out
 * from the moment a finger is down on it until the last one is lifted, wherever it has moved meanwhile: a thumb that slides
 * off while talking does not cut the sentence. A press that the button stops seeing (the screen goes, the mode changes) is let
 * go of, so that nothing transmits unheld.
 *
 * Muted or deafened, holding it sends nothing, as the desktop's key: it says why instead.
 */
@Composable
internal fun PushToTalkButton(
    look: PushToTalkButtonLook,
    onHeldChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnHeldChange by rememberUpdatedState(onHeldChange)
    // At once under the finger, before the controller answers: talking is shown as soon as it is pressed.
    var isPressed by remember { mutableStateOf(false) }
    val isTalking = look == PushToTalkButtonLook.TALKING || look == PushToTalkButtonLook.READY && isPressed
    val colors = ElementCallTheme.colors
    val background by animateColorAsState(
        targetValue = if (isTalking) colors.iconAccent else colors.bgSubtleSecondary,
        animationSpec = tween(TALKING_FADE_MS),
        label = "pushToTalkBackground",
    )
    val content = when {
        isTalking -> colors.onOverlay
        look == PushToTalkButtonLook.READY -> colors.textPrimary
        else -> colors.textSecondary
    }
    val label = stringResource(
        when {
            isTalking -> R.string.element_call_push_to_talk_talking
            look == PushToTalkButtonLook.MUTED -> R.string.element_call_push_to_talk_muted
            look == PushToTalkButtonLook.DEAFENED -> R.string.element_call_push_to_talk_deafened
            else -> R.string.element_call_push_to_talk_hold
        }
    )
    val description = stringResource(R.string.element_call_a11y_push_to_talk)
    Row(
        modifier = modifier
            .height(PUSH_TO_TALK_HEIGHT)
            .clip(CircleShape)
            .background(background)
            .border(1.dp, if (isTalking) Color.Transparent else colors.borderControl, CircleShape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false).consume()
                    isPressed = true
                    currentOnHeldChange(true)
                    try {
                        // Every move consumed, so the stage under the controls does not scroll while it is held.
                        do {
                            val event = awaitPointerEvent()
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                    } finally {
                        isPressed = false
                        currentOnHeldChange(false)
                    }
                }
            }
            .semantics {
                role = Role.Button
                contentDescription = description
                stateDescription = label
            }
            .testTag(ElementCallTestTags.PUSH_TO_TALK)
            .padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = if (look == PushToTalkButtonLook.READY || look == PushToTalkButtonLook.TALKING) {
                ElementCallTheme.icons.microphoneOn
            } else {
                ElementCallTheme.icons.microphoneOff
            },
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(24.dp),
        )
        Text(text = label, style = ElementCallTheme.typography.bodyLgMedium, color = content)
    }
}

/** Lattice: the hold-to-talk button's height, upright where it stacks over the control bar. */
internal val PUSH_TO_TALK_HEIGHT = 56.dp

/** Lattice: its width held sideways, beside the control bar. */
internal val PUSH_TO_TALK_SIDE_WIDTH = 168.dp

/** Lattice: the widest it gets upright, on a tablet. */
internal val PUSH_TO_TALK_MAX_WIDTH = 360.dp

private const val TALKING_FADE_MS = 90

@PreviewsDayNight
@Composable
internal fun PushToTalkButtonPreview() = ElementCallPreview {
    Column(
        modifier = Modifier.background(ElementCallTheme.colors.bgCanvas).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PushToTalkButtonLook.entries.forEach { look ->
            PushToTalkButton(look = look, onHeldChange = {}, modifier = Modifier.width(PUSH_TO_TALK_MAX_WIDTH))
        }
    }
}

// Lattice: push to talk on the call screen, upright over the control bar and sideways beside it, talking and muted.

@Preview(widthDp = 412, heightDp = 915, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun ElementCallScreenPushToTalkPreview(
    @PreviewParameter(PushToTalkElementCallScreenStatePreviewParam::class) state: ElementCallScreenState,
) = ElementCallPreview {
    ElementCallScreen(state = state)
}

@Preview(widthDp = 915, heightDp = 412, device = "spec:width=915dp,height=412dp,orientation=landscape", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun ElementCallScreenPushToTalkLandscapePreview(
    @PreviewParameter(PushToTalkElementCallScreenStatePreviewParam::class) state: ElementCallScreenState,
) = ElementCallPreview {
    ElementCallScreen(state = state)
}

open class PushToTalkElementCallScreenStatePreviewParam : PreviewParameterProvider<ElementCallScreenState> {
    private val pushToTalk = ElementCallVoiceInput.DEFAULT.copy(mode = ElementCallInputMode.PUSH_TO_TALK)

    override val values: Sequence<ElementCallScreenState>
        get() = sequenceOf(
            anElementCallScreenState(memberCount = 3, participants = aSmallGroup(), voiceInput = pushToTalk),
            anElementCallScreenState(memberCount = 3, participants = aSmallGroup(), voiceInput = pushToTalk, isPushToTalkTransmitting = true),
            anElementCallScreenState(memberCount = 3, participants = aSmallGroup(), voiceInput = pushToTalk, isMicrophoneMuted = true),
        )
}
