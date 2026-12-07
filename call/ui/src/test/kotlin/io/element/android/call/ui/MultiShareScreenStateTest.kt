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
import io.element.android.call.api.rtc.MatrixRtcPlaybackSource
import io.element.android.call.api.rtc.MatrixRtcStreamKind
import io.element.android.call.api.rtc.MatrixRtcStreamState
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

/** Lattice: one person sharing two screens at once, as the call screen shows it (spec-multistream). */
@OptIn(ExperimentalCoroutinesApi::class)
class MultiShareScreenStateTest {
    @get:Rule val warmUpRule = WarmUpRule()

    private val me = aCameraParticipant(memberId = "me", isLocal = true, isCameraMuted = true, userId = UserId("@me:example.org"))
    private val adaOneShare = aSharingParticipant(memberId = "ada", userId = UserId("@ada:example.org"))
    private val ada = adaOneShare.copy(streams = adaOneShare.streams + MatrixRtcStreamState(MatrixRtcStreamKind.SCREEN_SHARE_2, isMuted = false))
    private val ben = aCameraParticipant(memberId = "ben", isLocal = false, isCameraMuted = false, userId = UserId("@ben:example.org"))
    private val firstTileId = "ada#SCREEN_SHARE"
    private val secondTileId = "ada#SCREEN_SHARE_2"

    @Test
    fun `two shares of one person are two tiles, each numbered, beside their camera`() = runTest {
        val controller = FakeElementCallController(initialState = aSnapshot(watchedShares = setOf("ada", "ada#2")))

        moleculeFlow(RecompositionMode.Immediate) { rememberElementCallScreenState(controller, aNavigator()) }.test {
            val state = awaitItem()
            val first = state.tiles.single { it.tileId == firstTileId }
            val second = state.tiles.single { it.tileId == secondTileId }
            assertThat(listOf(first.screenNumber, second.screenNumber)).containsExactly(1, 2).inOrder()
            assertThat(listOf(first.shareKey, second.shareKey)).containsExactly("ada", "ada#2").inOrder()
            assertThat(state.tiles.single { it.tileId == "ada" }.isScreenShare).isFalse()
            assertThat(state.videoFrames.keys).containsAtLeast(firstTileId, secondTileId, "ada")
            // Each share plays its own sound, at its own volume.
            assertThat(second.playbackSource).isEqualTo(MatrixRtcPlaybackSource(ada.userId, MatrixRtcStreamKind.SCREEN_SHARE_AUDIO_2))
            assertThat(first.playbackSource).isEqualTo(MatrixRtcPlaybackSource(ada.userId, MatrixRtcStreamKind.SCREEN_SHARE_AUDIO))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a person's only share keeps its plain name`() = runTest {
        val controller = FakeElementCallController(initialState = aSnapshot(participants = listOf(me, adaOneShare, ben), watchedShares = setOf("ada")))

        moleculeFlow(RecompositionMode.Immediate) { rememberElementCallScreenState(controller, aNavigator()) }.test {
            assertThat(awaitItem().tiles.single { it.tileId == firstTileId }.screenNumber).isNull()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `each share is watched on its own`() = runTest {
        val controller = FakeElementCallController(initialState = aSnapshot(watchedShares = setOf("ada#2")))

        moleculeFlow(RecompositionMode.Immediate) { rememberElementCallScreenState(controller, aNavigator()) }.test {
            val state = awaitItem()
            assertThat(state.tiles.single { it.tileId == firstTileId }.isUnwatchedShare).isTrue()
            assertThat(state.tiles.single { it.tileId == secondTileId }.isUnwatchedShare).isFalse()
            assertThat(state.videoFrames).doesNotContainKey(firstTileId)
            assertThat(state.videoFrames).containsKey(secondTileId)
            assertThat(controller.videoFramesRequests.map { it.kind }).contains(MatrixRtcStreamKind.SCREEN_SHARE_2)
            assertThat(controller.videoFramesRequests.map { it.kind }).doesNotContain(MatrixRtcStreamKind.SCREEN_SHARE)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `Watch stream and Stop watching name the share`() = runTest {
        val controller = FakeElementCallController(initialState = aSnapshot(watchedShares = emptySet()))

        moleculeFlow(RecompositionMode.Immediate) { rememberElementCallScreenState(controller, aNavigator()) }.test {
            val state = awaitItem()
            val second = state.tiles.single { it.tileId == secondTileId }
            state.eventSink(ElementCallScreenEvent.WatchShare(second.shareKey))
            state.eventSink(ElementCallScreenEvent.StopWatchingShare(second.shareKey))

            assertThat(controller.watchingCalls).containsExactly("ada#2" to true, "ada#2" to false).inOrder()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `stopping one of two leaves the other's volume open, and its own closes`() = runTest {
        val controller = FakeElementCallController(initialState = aSnapshot(watchedShares = setOf("ada", "ada#2")))

        moleculeFlow(RecompositionMode.Immediate) { rememberElementCallScreenState(controller, aNavigator()) }.test {
            awaitItem().eventSink(ElementCallScreenEvent.ShowTileVolume(firstTileId))
            val open = consumeItemsUntilPredicate { it.volumeTile != null }.last()
            assertThat(open.volumeTile?.tileId).isEqualTo(firstTileId)

            open.eventSink(ElementCallScreenEvent.StopWatchingShare("ada#2"))
            controller.state.value = aSnapshot(watchedShares = setOf("ada"))
            val later = consumeItemsUntilPredicate { state -> state.tiles.single { it.tileId == secondTileId }.isUnwatchedShare }.last()
            assertThat(later.volumeTile?.tileId).isEqualTo(firstTileId)
            assertThat(later.tiles.single { it.tileId == firstTileId }.isUnwatchedShare).isFalse()

            later.eventSink(ElementCallScreenEvent.StopWatchingShare("ada"))
            consumeItemsUntilPredicate { it.volumeTile == null }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a share stopped is no longer fullscreen, and the other stays watched`() = runTest {
        val controller = FakeElementCallController(initialState = aSnapshot(watchedShares = setOf("ada", "ada#2")))

        moleculeFlow(RecompositionMode.Immediate) { rememberElementCallScreenState(controller, aNavigator()) }.test {
            awaitItem().eventSink(ElementCallScreenEvent.ToggleFullscreen(secondTileId))
            consumeItemsUntilPredicate { it.fullscreenTileId == secondTileId }

            controller.state.value = aSnapshot(watchedShares = setOf("ada"))

            val after = consumeItemsUntilPredicate { it.fullscreenTileId == null }.last()
            assertThat(after.tiles.single { it.tileId == firstTileId }.isUnwatchedShare).isFalse()
            assertThat(after.videoFrames).containsKey(firstTileId)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `each share carries who sees it, and its list closes when that share ends`() = runTest {
        val viewers = persistentMapOf(
            "ada" to persistentListOf(ElementCallShareViewer(ben.userId, isOlderApp = false)),
            "ada#2" to persistentListOf(ElementCallShareViewer(UserId("@cleo:example.org"), isOlderApp = false)),
        )
        val controller = FakeElementCallController(initialState = aSnapshot(watchedShares = setOf("ada", "ada#2"), shareViewers = viewers))

        moleculeFlow(RecompositionMode.Immediate) { rememberElementCallScreenState(controller, aNavigator()) }.test {
            val state = awaitItem()
            assertThat(state.tiles.single { it.tileId == firstTileId }.viewers.map { it.displayName }).containsExactly("Ben Okafor")
            assertThat(state.tiles.single { it.tileId == secondTileId }.viewers.map { it.displayName }).containsExactly("Cleo")

            state.eventSink(ElementCallScreenEvent.ShowShareViewers("ada#2"))
            val shown = consumeItemsUntilPredicate { it.shownShareViewers != null }.last()
            assertThat(shown.shownShareViewers!!.map { it.displayName }).containsExactly("Cleo")

            // Share 2 ends, share 1 runs on.
            controller.state.value = aSnapshot(participants = listOf(me, adaOneShare, ben), watchedShares = setOf("ada"), shareViewers = viewers)
            val after = consumeItemsUntilPredicate { it.shownShareViewers == null }.last()
            assertThat(after.tiles.single { it.tileId == firstTileId }.screenNumber).isNull()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a share not watched has no volume, the other has`() = runTest {
        val controller = FakeElementCallController(initialState = aSnapshot(watchedShares = setOf("ada#2")))

        moleculeFlow(RecompositionMode.Immediate) { rememberElementCallScreenState(controller, aNavigator()) }.test {
            val state = awaitItem()
            state.eventSink(ElementCallScreenEvent.ShowTileVolume(firstTileId))
            assertThat((listOf(state) + consumeItemsUntilTimeout()).last().volumeTile).isNull()

            state.eventSink(ElementCallScreenEvent.ShowTileVolume(secondTileId))
            assertThat(consumeItemsUntilPredicate { it.volumeTile != null }.last().volumeTile?.tileId).isEqualTo(secondTileId)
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
