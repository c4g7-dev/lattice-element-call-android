/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.call.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import io.element.android.call.api.ElementCallInputMode
import io.element.android.call.api.ElementCallVoiceInput
import io.element.android.call.api.rtc.MatrixRtcStreamKind
import io.element.android.call.tests.testutils.robolectric.RobolectricTest
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test

/** Lattice: held sideways, the chrome that floats over the stage and the stage keep out of each other's way. */
class LandscapeChromeTest : RobolectricTest() {
    /** Lattice: the stage is told the control bar's width as the bar draws it, to know whether the bar is under the side column. */
    @Test
    fun `Lattice - the control bar is as wide as the stage is told, with or without its fifth control and push to talk`() =
        runAndroidComposeUiTest<ComponentActivity> {
            val pushToTalk = ElementCallVoiceInput(mode = ElementCallInputMode.PUSH_TO_TALK)
            val states = listOf(
                anElementCallScreenState().copy(extraActions = persistentListOf()),
                anElementCallScreenState(isScreenShareAvailable = true),
                anElementCallScreenState(isScreenShareAvailable = true, voiceInput = pushToTalk),
            )
            assertThat(states.map { it.barSlot == null }).containsExactly(true, false, false).inOrder()
            var state by mutableStateOf(states.first())
            setContent {
                CompositionLocalProvider(LocalInspectionMode provides true) {
                    Box(modifier = Modifier.requiredSize(915.dp, 412.dp)) { ElementCallScreen(state = state) }
                }
            }
            for (candidate in states) {
                state = candidate
                waitForIdle()
                val pill = onNodeWithTag(ElementCallTestTags.CONTROLS_PILL).getBoundsInRoot()
                val end = if (candidate.showsPushToTalkButton) onNodeWithTag(ElementCallTestTags.PUSH_TO_TALK).getBoundsInRoot().right else pill.right
                val told = controlsBarWidth(candidate, pushToTalkBeside = candidate.showsPushToTalkButton)
                assertThat((end - pill.left).value).isWithin(0.5f).of(told.value)
            }
        }

    /**
     * Lattice: held sideways, the top bar floats over the stage: its settings button keeps off the column beside the share,
     * and the share's Stop watching sits beside its minimise button, not under it.
     */
    @Test
    fun `Lattice - held sideways the top bar's buttons keep off the column and the share's own buttons`() = runAndroidComposeUiTest<ComponentActivity> {
        val shareTileId = "$A_REMOTE_MEMBER_ID#${MatrixRtcStreamKind.SCREEN_SHARE}"
        val states = listOf(null, shareTileId).map { focused ->
            anElementCallScreenState(
                participants = listOf(aLocalParticipant(), aRemoteSharingParticipant()) + (1..2).map { aCrowdParticipant(it) },
                focusedTileId = focused,
            )
        }
        var state by mutableStateOf(states.first())
        setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                Box(modifier = Modifier.requiredSize(915.dp, 412.dp)) { ElementCallScreen(state = state) }
            }
        }
        for (candidate in states) {
            state = candidate
            waitForIdle()

            val settings = onNodeWithTag(ElementCallTestTags.SETTINGS).getBoundsInRoot()
            val settingsRect = with(density) { Rect(settings.left.toPx(), settings.top.toPx(), settings.right.toPx(), settings.bottom.toPx()) }
            val column = candidate.tiles.map { it.tileId }.filter { it != shareTileId }
                .flatMap { id -> onAllNodesWithTag(ElementCallTestTags.tile(id)).fetchSemanticsNodes().map { it.boundsInRoot } }
            assertThat(column).isNotEmpty()
            for (tile in column) assertThat(tile.overlaps(settingsRect)).isFalse()

            val minimise = onNodeWithContentDescription(activity!!.getString(R.string.element_call_a11y_minimize_call)).getBoundsInRoot()
            val share = candidate.tiles.first { it.tileId == shareTileId }
            val stopWatching = onAllNodesWithTag(ElementCallTestTags.stopWatching(share.shareKey)).fetchSemanticsNodes()
            assertThat(stopWatching).isNotEmpty()
            for (node in stopWatching) {
                assertThat(with(density) { node.boundsInRoot.left.toDp() }.value).isAtLeast(minimise.right.value)
            }
        }
    }
}
