/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.ui

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import io.element.android.call.api.rtc.MatrixRtcStreamKind
import io.element.android.call.ui.preview.ElementCallPreview
import io.element.android.call.ui.preview.PreviewsDayNight
import io.element.android.call.ui.theme.ElementCallTheme

/**
 * Lattice: the buttons of a focused tile, in its corner as the desktop has them: fullscreen, and back to every tile.
 * They come and go with the stage's chrome, so a tap on the focused tile clears the picture of them too.
 */
@Composable
internal fun FocusedTileButtons(
    isVisible: Boolean,
    onExpand: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(visible = isVisible, enter = fadeIn(), exit = fadeOut(), modifier = modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FocusButton(
                icon = Icons.Rounded.GridView,
                description = stringResource(R.string.element_call_a11y_exit_focus),
                onClick = onBack,
                modifier = Modifier.testTag(ElementCallTestTags.FOCUS_BACK),
            )
            FocusButton(
                icon = Icons.Rounded.OpenInFull,
                description = stringResource(R.string.element_call_a11y_enter_fullscreen),
                onClick = onExpand,
                modifier = Modifier.testTag(ElementCallTestTags.FOCUS_EXPAND),
            )
        }
    }
}

@Composable
private fun FocusButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(
        onClick = onClick,
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = ElementCallTheme.colors.overlayScrim,
            contentColor = ElementCallTheme.colors.onOverlay,
        ),
        modifier = modifier.size(40.dp),
    ) {
        Icon(imageVector = icon, contentDescription = description, modifier = Modifier.size(20.dp))
    }
}

/** Ourselves, Bob and four more, Bob sharing his screen: enough for a strip that scrolls. */
private fun aFocusGroup() = listOf(aLocalParticipant(), aRemoteSharingParticipant()) + (1..4).map { aCrowdParticipant(it) }

internal class FocusedElementCallScreenStatePreviewParam : PreviewParameterProvider<ElementCallScreenState> {
    override val values = sequenceOf(
        // Bob's camera focused, the chrome up: the buttons in its corner.
        anElementCallScreenState(participants = aFocusGroup(), memberCount = 6, roomName = "Lounge", focusedTileId = A_REMOTE_MEMBER_ID),
        // His screen focused, shown whole, the chrome hidden by a tap on it.
        anElementCallScreenState(
            participants = aFocusGroup(),
            memberCount = 6,
            roomName = "Lounge",
            focusedTileId = "$A_REMOTE_MEMBER_ID#${MatrixRtcStreamKind.SCREEN_SHARE}",
            isStageChromeVisible = false,
        ),
        // A call of three: the strip holds the other two.
        anElementCallScreenState(participants = aSmallGroup(), memberCount = 3, roomName = "Lounge", focusedTileId = aCrowdMemberId(1)),
    )
}

// Lattice: a focused tile, large with the others in a strip, as a click on a tile does on the desktop.
@PreviewsDayNight
@Composable
internal fun CallFocusPreview(@PreviewParameter(FocusedElementCallScreenStatePreviewParam::class) state: ElementCallScreenState) = ElementCallPreview {
    ElementCallScreen(state = state)
}

// Lattice: the same, held sideways: the strip is a column on the trailing side.
@Preview(device = "spec:width=640dp,height=360dp,orientation=landscape", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun CallFocusLandscapePreview() = ElementCallPreview {
    ElementCallScreen(
        state = anElementCallScreenState(participants = aFocusGroup(), memberCount = 6, roomName = "Lounge", focusedTileId = A_REMOTE_MEMBER_ID),
    )
}
