/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.ui

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import io.element.android.call.api.ElementCallRoomMember
import io.element.android.call.api.ElementCallStageLayout
import io.element.android.call.api.rtc.MatrixRtcConnectionState
import io.element.android.call.api.rtc.MatrixRtcParticipant
import io.element.android.call.api.rtc.MatrixRtcStreamKind
import io.element.android.call.api.rtc.MatrixRtcStreamState
import io.element.android.call.api.rtc.id.UserId
import io.element.android.call.ui.preview.ElementCallPreview

// Lattice: the call at the shapes a stage takes (a phone either way up, a tablet, a tablet's half in split screen), with the chrome
// shown and hidden, to see that nothing anyone needs is under the control bar and that nothing moves when it comes and goes.

@Preview(widthDp = 412, heightDp = 915, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun ElementCallScreenPhonePreview(
    @PreviewParameter(ShapesElementCallScreenStatePreviewParam::class) state: ElementCallScreenState,
) = ElementCallPreview {
    ElementCallScreen(state = state)
}

@Preview(widthDp = 915, heightDp = 412, device = "spec:width=915dp,height=412dp,orientation=landscape", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun ElementCallScreenPhoneLandscapePreview(
    @PreviewParameter(ShapesElementCallScreenStatePreviewParam::class) state: ElementCallScreenState,
) = ElementCallPreview {
    ElementCallScreen(state = state)
}

@Preview(widthDp = 1280, heightDp = 800, device = "spec:width=1280dp,height=800dp,orientation=landscape", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun ElementCallScreenTabletPreview(
    @PreviewParameter(ShapesElementCallScreenStatePreviewParam::class) state: ElementCallScreenState,
) = ElementCallPreview {
    ElementCallScreen(state = state)
}

@Preview(widthDp = 1280, heightDp = 400, device = "spec:width=1280dp,height=400dp,orientation=landscape", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
internal fun ElementCallScreenSplitScreenPreview(
    @PreviewParameter(ShapesElementCallScreenStatePreviewParam::class) state: ElementCallScreenState,
) = ElementCallPreview {
    ElementCallScreen(state = state)
}

internal class ShapesElementCallScreenStatePreviewParam : PreviewParameterProvider<ElementCallScreenState> {
    override val values = sequenceOf(
        // Bob shares his screen with Alice (us), Carol and Dan: the share large, the four people beside it or under it.
        aShapeState(people = 4, isSharing = true),
        aShapeState(people = 4, isSharing = true, isStageChromeVisible = false),
        // Six people and no share: the grid.
        aShapeState(people = 6),
        aShapeState(people = 6, isStageChromeVisible = false),
        // The same six in the equal grid.
        aShapeState(people = 6, stageLayout = ElementCallStageLayout.EQUAL_GRID),
        // Five: the small call's rows.
        aShapeState(people = 5),
        // Bob's share focused, the others in the strip.
        aShapeState(people = 4, isSharing = true, focusedTileId = "$A_REMOTE_MEMBER_ID#${MatrixRtcStreamKind.SCREEN_SHARE}"),
    )
}

private fun aShapeState(
    people: Int,
    isSharing: Boolean = false,
    isStageChromeVisible: Boolean = true,
    stageLayout: ElementCallStageLayout = ElementCallStageLayout.AUTOMATIC,
    focusedTileId: String? = null,
): ElementCallScreenState {
    val bob = if (isSharing) aRemoteSharingParticipant() else aRemoteParticipant()
    val others = SHAPE_NAMES.drop(2).take(people - 2).mapIndexed { index, name -> aNamedParticipant(index + 1, name) }
    return anElementCallScreenState(
        participants = listOf(aLocalParticipant(), bob) + others,
        memberCount = people,
        roomName = "Lounge",
        isStageChromeVisible = isStageChromeVisible,
        stageLayout = stageLayout,
        focusedTileId = focusedTileId,
        roomMembers = SHAPE_NAMES.associate { name ->
            val userId = UserId("@${name.lowercase()}:example.org")
            userId to ElementCallRoomMember(userId = userId, displayName = name, avatarUrl = null)
        },
    )
}

private fun aNamedParticipant(index: Int, name: String) = MatrixRtcParticipant(
    memberId = aCrowdMemberId(index),
    userId = UserId("@${name.lowercase()}:example.org"),
    deviceId = "DEVICE$index",
    isLocal = false,
    connection = MatrixRtcConnectionState.CONNECTED,
    unableToDecrypt = null,
    streams = listOf(MatrixRtcStreamState(MatrixRtcStreamKind.MICROPHONE, isMuted = index % 2 == 1)),
)

/** Alice is us and Bob is [aRemoteParticipant]; the rest are a crowd with names. */
private val SHAPE_NAMES = listOf("Alice", "Bob", "Carol", "Dan", "Erin", "Frank")
