/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.ui

import app.cash.molecule.RecompositionMode
import app.cash.molecule.moleculeFlow
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.element.android.call.api.ElementCallConnection
import io.element.android.call.api.ElementCallData
import io.element.android.call.api.ElementCallRoomMember
import io.element.android.call.api.ElementCallShareViewer
import io.element.android.call.api.ElementCallSnapshot
import io.element.android.call.api.rtc.MatrixRtcParticipant
import io.element.android.call.api.rtc.MatrixRtcStreamKind
import io.element.android.call.api.rtc.id.UserId
import io.element.android.call.test.A_ROOM_ID
import io.element.android.call.test.FakeElementCallController
import io.element.android.call.test.aCameraParticipant
import io.element.android.call.test.aSharingParticipant
import io.element.android.call.tests.testutils.WarmUpRule
import io.element.android.call.tests.testutils.consumeItemsUntilPredicate
import io.element.android.call.tests.testutils.consumeItemsUntilTimeout
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

/** Lattice: opt-in watching as the screen shows it, over [FakeElementCallController]. */
@OptIn(ExperimentalCoroutinesApi::class)
class ShareWatchingScreenStateTest {
    @get:Rule val warmUpRule = WarmUpRule()

    private val me = aCameraParticipant(memberId = "me", isLocal = true, isCameraMuted = true, userId = UserId("@me:example.org"))
    private val ada = aSharingParticipant(memberId = "ada", userId = UserId("@ada:example.org"))
    private val ben = aCameraParticipant(memberId = "ben", isLocal = false, isCameraMuted = false, userId = UserId("@ben:example.org"))
    private val shareTileId = "ada#SCREEN_SHARE"

    @Test
    fun `a share not watched opens no video and says so on its tile`() = runTest {
        val controller = FakeElementCallController(initialState = aSnapshot(watchedShares = emptySet()))

        moleculeFlow(RecompositionMode.Immediate) { rememberElementCallScreenState(controller, aNavigator()) }.test {
            val state = awaitItem()
            val share = state.tiles.single { it.tileId == shareTileId }
            assertThat(share.isUnwatchedShare).isTrue()
            assertThat(share.hasVideo).isFalse()
            assertThat(state.videoFrames).doesNotContainKey(shareTileId)
            assertThat(controller.videoFramesRequests.map { it.kind }).doesNotContain(MatrixRtcStreamKind.SCREEN_SHARE)
            // Ada's camera is not a share, and is drawn as ever.
            assertThat(state.videoFrames).containsKey("ada")
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a watched share opens its video, as a host that does not choose watches every share`() = runTest {
        for (watched in listOf(setOf("ada"), null)) {
            val controller = FakeElementCallController(initialState = aSnapshot(watchedShares = watched))

            moleculeFlow(RecompositionMode.Immediate) { rememberElementCallScreenState(controller, aNavigator()) }.test {
                val state = awaitItem()
                assertThat(state.tiles.single { it.tileId == shareTileId }.isUnwatchedShare).isFalse()
                assertThat(state.videoFrames).containsKey(shareTileId)
                cancelAndIgnoreRemainingEvents()
            }
        }
    }

    @Test
    fun `Watch stream and Stop watching go to the controller`() = runTest {
        val controller = FakeElementCallController(initialState = aSnapshot(watchedShares = emptySet()))

        moleculeFlow(RecompositionMode.Immediate) { rememberElementCallScreenState(controller, aNavigator()) }.test {
            val state = awaitItem()
            state.eventSink(ElementCallScreenEvent.WatchShare("ada"))
            state.eventSink(ElementCallScreenEvent.StopWatchingShare("ada"))

            assertThat(controller.watchingCalls).containsExactly("ada" to true, "ada" to false).inOrder()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a share not watched has no volume and no fullscreen`() = runTest {
        val controller = FakeElementCallController(initialState = aSnapshot(watchedShares = emptySet()))

        moleculeFlow(RecompositionMode.Immediate) { rememberElementCallScreenState(controller, aNavigator()) }.test {
            val state = awaitItem()
            state.eventSink(ElementCallScreenEvent.ShowTileVolume(shareTileId))
            state.eventSink(ElementCallScreenEvent.ToggleFullscreen(shareTileId))

            val later = listOf(state) + consumeItemsUntilTimeout()
            assertThat(later.last().volumeTile).isNull()
            assertThat(later.last().fullscreenTileId).isNull()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `Stop watching from the volume sheet closes it, and a share no longer watched leaves fullscreen`() = runTest {
        val controller = FakeElementCallController(initialState = aSnapshot(watchedShares = setOf("ada")))

        moleculeFlow(RecompositionMode.Immediate) { rememberElementCallScreenState(controller, aNavigator()) }.test {
            awaitItem().eventSink(ElementCallScreenEvent.ShowTileVolume(shareTileId))
            consumeItemsUntilPredicate { it.volumeTile != null }.last().eventSink(ElementCallScreenEvent.ToggleFullscreen(shareTileId))
            val fullscreen = consumeItemsUntilPredicate { it.fullscreenTileId == shareTileId }.last()

            fullscreen.eventSink(ElementCallScreenEvent.StopWatchingShare("ada"))
            consumeItemsUntilPredicate { it.volumeTile == null }
            controller.state.value = aSnapshot(watchedShares = emptySet())

            consumeItemsUntilPredicate { it.fullscreenTileId == null }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a share's tile carries who sees it, us first as You, then by name`() = runTest {
        val viewers = persistentMapOf(
            "ada" to persistentListOf(
                ElementCallShareViewer(ben.userId, isOlderApp = true),
                ElementCallShareViewer(me.userId, isOlderApp = false),
                ElementCallShareViewer(UserId("@cleo:example.org"), isOlderApp = false),
            ),
        )
        val controller = FakeElementCallController(initialState = aSnapshot(watchedShares = setOf("ada"), shareViewers = viewers))

        moleculeFlow(RecompositionMode.Immediate) { rememberElementCallScreenState(controller, aNavigator()) }.test {
            val state = awaitItem()
            val share = state.tiles.single { it.tileId == shareTileId }
            assertThat(share.viewers.map { it.isYou to it.displayName }).containsExactly(
                true to "@me:example.org",
                false to "Ben Okafor",
                false to "Cleo",
            ).inOrder()
            assertThat(share.viewers.single { it.userId == ben.userId }.isOlderApp).isTrue()
            // A person's tile has none.
            assertThat(state.tiles.single { it.tileId == "ben" }.viewers).isEmpty()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the eye opens the list of its share, and the list closes when the share ends`() = runTest {
        val viewers = persistentMapOf("ada" to persistentListOf(ElementCallShareViewer(ben.userId, isOlderApp = false)))
        val controller = FakeElementCallController(initialState = aSnapshot(watchedShares = setOf("ada"), shareViewers = viewers))

        moleculeFlow(RecompositionMode.Immediate) { rememberElementCallScreenState(controller, aNavigator()) }.test {
            val first = awaitItem()
            assertThat(first.shownShareViewers).isNull()
            first.eventSink(ElementCallScreenEvent.ShowShareViewers("ada"))
            val shown = consumeItemsUntilPredicate { it.shownShareViewers != null }.last()
            assertThat(shown.shownShareViewers!!.map { it.userId }).containsExactly(ben.userId)

            controller.state.value = aSnapshot(participants = listOf(me, ben), watchedShares = emptySet())

            consumeItemsUntilPredicate { it.shownShareViewers == null }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `our own share's viewers are for the sharing banner, zero included`() = runTest {
        val controller = FakeElementCallController(
            initialState = aSnapshot(participants = listOf(me, ben), watchedShares = emptySet()).copy(isScreenSharing = true),
        )

        moleculeFlow(RecompositionMode.Immediate) { rememberElementCallScreenState(controller, aNavigator()) }.test {
            assertThat(awaitItem().ownShareViewers).isEmpty()

            controller.state.value = controller.state.value!!.copy(
                shareViewers = persistentMapOf("me" to persistentListOf(ElementCallShareViewer(ben.userId, isOlderApp = false))),
            )
            val state = consumeItemsUntilPredicate { it.ownShareViewers.isNotEmpty() }.last()
            assertThat(state.ownShareViewers.map { it.displayName }).containsExactly("Ben Okafor")

            state.eventSink(ElementCallScreenEvent.ShowShareViewers("me"))
            assertThat(consumeItemsUntilPredicate { it.shownShareViewers != null }.last().shownShareViewers!!.map { it.userId }).containsExactly(ben.userId)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the Preferences sheet shows and sets Watch streams automatically`() = runTest {
        val controller = FakeElementCallController(initialState = aSnapshot(watchedShares = emptySet()))

        moleculeFlow(RecompositionMode.Immediate) { rememberElementCallScreenState(controller, aNavigator()) }.test {
            val state = awaitItem()
            assertThat(state.watchStreamsAutomatically).isFalse()

            state.eventSink(ElementCallScreenEvent.SetWatchStreamsAutomatically(true))

            assertThat(consumeItemsUntilPredicate { it.watchStreamsAutomatically }.last().watchStreamsAutomatically).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun aSnapshot(
        participants: List<MatrixRtcParticipant> = listOf(me, ada, ben),
        watchedShares: Set<String>?,
        shareViewers: ImmutableMap<String, ImmutableList<ElementCallShareViewer>> = persistentMapOf(),
    ) = ElementCallSnapshot(
        callData = ElementCallData(roomId = A_ROOM_ID, isAudioCall = false, isStartingCall = true),
        connection = ElementCallConnection.Connected,
        isMicrophonePermissionGranted = true,
        roster = participants.previewTiles().previewRoster(),
        ownTile = participants.previewOwnTile(),
        roomMembers = persistentMapOf(
            ben.userId to ElementCallRoomMember(userId = ben.userId, displayName = "Ben Okafor", avatarUrl = null),
            UserId("@cleo:example.org") to ElementCallRoomMember(userId = UserId("@cleo:example.org"), displayName = "Cleo", avatarUrl = null),
        ),
        watchedShares = watchedShares?.toImmutableSet(),
        shareViewers = shareViewers,
    )

    private fun aNavigator() = object : ElementCallNavigator {
        override fun close() = Unit
        override fun minimize() = Unit
        override fun requestCameraPermission() = Unit
        override fun requestScreenCapture() = Unit
        override fun openAppSettings() = Unit
        override fun requestMicrophonePermission() = Unit
    }
}
