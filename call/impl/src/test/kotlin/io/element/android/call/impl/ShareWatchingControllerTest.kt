/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl

import android.content.Intent
import com.google.common.truth.Truth.assertThat
import io.element.android.call.api.ElementCallData
import io.element.android.call.api.ElementCallOptions
import io.element.android.call.api.ElementCallRoomContext
import io.element.android.call.api.ElementCallServerBudget
import io.element.android.call.api.ElementCallShareViewer
import io.element.android.call.api.analytics.NoOpElementCallAnalytics
import io.element.android.call.api.rtc.MatrixRtcDevice
import io.element.android.call.api.rtc.MatrixRtcMembership
import io.element.android.call.api.rtc.MatrixRtcScreenCaptureToken
import io.element.android.call.api.rtc.MatrixRtcScreenShareOptions
import io.element.android.call.api.rtc.MatrixRtcServerBudget
import io.element.android.call.api.rtc.MatrixRtcTileId
import io.element.android.call.api.rtc.MatrixRtcTileKind
import io.element.android.call.api.rtc.MatrixRtcToDeviceMessage
import io.element.android.call.api.rtc.id.UserId
import io.element.android.call.impl.connection.CallServerPinger
import io.element.android.call.impl.watch.WatchDevice
import io.element.android.call.impl.watch.WatchingCodec
import io.element.android.call.test.A_ROOM_ID
import io.element.android.call.test.FakeElementCallLifecycleListener
import io.element.android.call.test.FakeElementCallPreferencesStore
import io.element.android.call.test.FakeElementCallRoomContextProvider
import io.element.android.call.test.FakeMatrixRtcCall
import io.element.android.call.test.FakeMatrixRtcClient
import io.element.android.call.test.FakeMatrixRtcMediaSession
import io.element.android.call.test.aTile
import io.element.android.call.test.aWindowedRoster
import io.element.android.call.test.audio.FakeAudioFocus
import io.element.android.call.test.audio.FakeCallAudioDeviceController
import io.element.android.call.tests.testutils.WarmUpRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

private const val ADA_MEMBER_ID = "2921a8e353fbc938be76f5b2f4946178"
private const val BEN_MEMBER_ID = "3d7f0c7c6f2a4d0b9e8a1c5b7d6e4f21"
private val ME = UserId("@me:example.org")
private val ADA = UserId("@ada:example.org")
private val BEN = UserId("@ben:example.org")

/**
 * Lattice: opt-in watching through the controller (spec-watching), over the fakes: the members and the roster in, what the
 * media session receives and the to-device messages out, and who watches into the snapshot. The rules themselves are
 * `WatchCoordinatorTest`'s.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ShareWatchingControllerTest {
    @get:Rule val warmUpRule = WarmUpRule()

    @Test
    fun `a share is released until Watch stream, which the others hear of`() = runTest {
        val (controller, rtcCall, session) = aCallWithAdaSharing()

        assertThat(session.watchedShares).isEmpty()
        assertThat(controller.state.value?.watchedShares).isEmpty()
        assertThat(controller.state.value?.isUnwatchedShare(MatrixRtcTileId(ADA_MEMBER_ID, MatrixRtcTileKind.SCREEN_SHARE))).isTrue()
        // Our state, empty, to every other device as we join.
        advanceTimeBy(2_000)
        val introduction = rtcCall.sentToDevice.single()
        assertThat(introduction.type).isEqualTo(WatchingCodec.EVENT_TYPE)
        assertThat(WatchingCodec.decode(introduction.contentJson, A_ROOM_ID.value)?.watching).isEmpty()
        assertThat(introduction.recipients).containsExactly(MatrixRtcDevice(ADA, "ADADEVICE"), MatrixRtcDevice(BEN, "BENDEVICE"))

        controller.setWatching(ADA_MEMBER_ID, true)
        runCurrent()
        assertThat(session.watchedShares).containsExactly(ADA_MEMBER_ID)
        assertThat(controller.state.value?.watchedShares).containsExactly(ADA_MEMBER_ID)
        assertThat(controller.state.value?.shareViewers?.get(ADA_MEMBER_ID)).containsExactly(ElementCallShareViewer(ME, isOlderApp = false))
        advanceTimeBy(300)
        assertThat(WatchingCodec.decode(rtcCall.sentToDevice.last().contentJson, A_ROOM_ID.value)?.watching)
            .containsExactly(WatchDevice(ADA.value, "ADADEVICE"))

        controller.setWatching(ADA_MEMBER_ID, false)
        runCurrent()
        assertThat(session.watchedShares).isEmpty()
    }

    @Test
    fun `with Watch streams automatically on a share is received as it starts`() = runTest {
        val (controller, _, session) = aCallWithAdaSharing(
            preferencesStore = FakeElementCallPreferencesStore().apply { watchStreamsAutomatically = true },
        )

        assertThat(session.watchedShares).containsExactly(ADA_MEMBER_ID)
        assertThat(controller.preferences.value.watchStreamsAutomatically).isTrue()
    }

    @Test
    fun `the setting set from the call is kept and watches what runs`() = runTest {
        val preferencesStore = FakeElementCallPreferencesStore()
        val (controller, _, session) = aCallWithAdaSharing(preferencesStore = preferencesStore)

        controller.setWatchStreamsAutomatically(true)
        runCurrent()

        assertThat(preferencesStore.watchStreamsAutomatically).isTrue()
        assertThat(session.watchedShares).containsExactly(ADA_MEMBER_ID)
    }

    @Test
    fun `who watches comes from encrypted messages only`() = runTest {
        val (controller, rtcCall, _) = aCallWithAdaSharing()

        rtcCall.receivedToDevice.emit(WatchingCodec.EVENT_TYPE to aWatchingMessage(BEN, "BENDEVICE", isEncrypted = false))
        runCurrent()
        assertThat(controller.state.value?.shareViewers?.get(ADA_MEMBER_ID)).isEmpty()

        rtcCall.receivedToDevice.emit(WatchingCodec.EVENT_TYPE to aWatchingMessage(BEN, "BENDEVICE", isEncrypted = true))
        runCurrent()
        assertThat(controller.state.value?.shareViewers?.get(ADA_MEMBER_ID)).containsExactly(ElementCallShareViewer(BEN, isOlderApp = false))
    }

    @Test
    fun `our own share's viewers reach the snapshot, and it is never released`() = runTest {
        val (controller, rtcCall, session) = aCallWithAdaSharing()
        session.setScreenShareEnabled(enabled = true, token = MatrixRtcScreenCaptureToken(Intent()), options = MatrixRtcScreenShareOptions.DEFAULT)
        runCurrent()

        rtcCall.receivedToDevice.emit(
            WatchingCodec.EVENT_TYPE to MatrixRtcToDeviceMessage(
                sender = BEN.value,
                contentJson = WatchingCodec.encode(A_ROOM_ID.value, "BENDEVICE", setOf(WatchDevice(ME.value, "MYDEVICE"))),
                isEncrypted = true,
            ),
        )
        runCurrent()

        assertThat(controller.state.value?.shareViewers?.get(session.localMemberId)).containsExactly(ElementCallShareViewer(BEN, isOlderApp = false))
        assertThat(session.watchedShares).doesNotContain(session.localMemberId)
    }

    @Test
    fun `Lattice - the server's budget counts everybody for our share, watching or not, as the desktop does`() = runTest {
        val (controller, rtcCall, session) = aCallWithAdaSharing(serverBudget = { 20.0 })
        rtcCall.memberCount.value = 3
        runCurrent()
        val sent = session.serverBudgets.size

        session.setScreenShareEnabled(enabled = true, token = MatrixRtcScreenCaptureToken(Intent()), options = MatrixRtcScreenShareOptions.DEFAULT)
        runCurrent()
        val benWatches = WatchingCodec.encode(A_ROOM_ID.value, "BENDEVICE", setOf(WatchDevice(ME.value, "MYDEVICE")))
        rtcCall.receivedToDevice.emit(WatchingCodec.EVENT_TYPE to MatrixRtcToDeviceMessage(BEN.value, benWatches, isEncrypted = true))
        runCurrent()

        // Both others, whoever watches: the share is never held for fewer than the call's members.
        assertThat(session.serverBudgets.drop(sent - 1).toSet()).containsExactly(MatrixRtcServerBudget(mbps = 20.0, viewers = 2))
        assertThat(controller.state.value?.shareViewers?.get(session.localMemberId)).containsExactly(ElementCallShareViewer(BEN, isOlderApp = false))
    }

    @Test
    fun `Lattice - counting the share's watchers, the server's budget follows them as they start and stop watching`() = runTest {
        val (_, rtcCall, session) = aCallWithAdaSharing(serverBudget = { 20.0 }, budgetCountsShareWatchers = true)
        rtcCall.memberCount.value = 3
        runCurrent()
        assertThat(session.serverBudgets.last()).isEqualTo(MatrixRtcServerBudget(mbps = 20.0, viewers = 2))

        session.setScreenShareEnabled(enabled = true, token = MatrixRtcScreenCaptureToken(Intent()), options = MatrixRtcScreenShareOptions.DEFAULT)
        runCurrent()
        // Nobody watches yet: the share is sent to nobody, the camera to both.
        assertThat(session.serverBudgets.last()).isEqualTo(MatrixRtcServerBudget(mbps = 20.0, viewers = 2, shareViewers = 0))

        val benWatches = WatchingCodec.encode(A_ROOM_ID.value, "BENDEVICE", setOf(WatchDevice(ME.value, "MYDEVICE")))
        rtcCall.receivedToDevice.emit(WatchingCodec.EVENT_TYPE to MatrixRtcToDeviceMessage(BEN.value, benWatches, isEncrypted = true))
        runCurrent()
        assertThat(session.serverBudgets.last()).isEqualTo(MatrixRtcServerBudget(mbps = 20.0, viewers = 2, shareViewers = 1))

        val benStops = WatchingCodec.encode(A_ROOM_ID.value, "BENDEVICE", emptySet<WatchDevice>())
        rtcCall.receivedToDevice.emit(WatchingCodec.EVENT_TYPE to MatrixRtcToDeviceMessage(BEN.value, benStops, isEncrypted = true))
        runCurrent()
        assertThat(session.serverBudgets.last()).isEqualTo(MatrixRtcServerBudget(mbps = 20.0, viewers = 2, shareViewers = 0))

        // The share stops: back to everybody, for the next.
        session.setScreenShareEnabled(enabled = false)
        runCurrent()
        assertThat(session.serverBudgets.last()).isEqualTo(MatrixRtcServerBudget(mbps = 20.0, viewers = 2))
    }

    @Test
    fun `a share whose sharer's membership names no device is received as before`() = runTest {
        val (_, rtcCall, session) = aCallWithAdaSharing()

        rtcCall.members.value = rtcCall.members.value.map { if (it.memberId == ADA_MEMBER_ID) it.copy(deviceId = null) else it }
        runCurrent()

        assertThat(session.watchedShares).containsExactly(ADA_MEMBER_ID)
    }

    private fun aWatchingMessage(sender: UserId, deviceId: String, isEncrypted: Boolean) = MatrixRtcToDeviceMessage(
        sender = sender.value,
        contentJson = WatchingCodec.encode(A_ROOM_ID.value, deviceId, setOf(WatchDevice(ADA.value, "ADADEVICE"))),
        isEncrypted = isEncrypted,
    )

    /** Three in the call - us, Ada sharing her screen, Ben - with media up. */
    private fun TestScope.aCallWithAdaSharing(
        preferencesStore: FakeElementCallPreferencesStore = FakeElementCallPreferencesStore(),
        serverBudget: ElementCallServerBudget? = null,
        budgetCountsShareWatchers: Boolean = false,
    ): Triple<DefaultElementCallController, FakeMatrixRtcCall, FakeMatrixRtcMediaSession> {
        val rtcClient = FakeMatrixRtcClient()
        val controller = DefaultElementCallController(
            scope = backgroundScope,
            platform = FakeElementCallPlatform(),
            rtcClient = rtcClient,
            audioDeviceController = FakeCallAudioDeviceController(),
            audioFocus = FakeAudioFocus(requestAudioFocusResult = {}, releaseAudioFocusResult = {}),
            lifecycleListener = FakeElementCallLifecycleListener(),
            roomContextProvider = FakeElementCallRoomContextProvider(
                roomContext = ElementCallRoomContext(displayName = "A room", isDm = false, members = emptyMap()),
            ),
            options = ElementCallOptions(serverBudget = serverBudget),
            preferencesStore = preferencesStore,
            analytics = NoOpElementCallAnalytics,
            pinger = CallServerPinger.NONE,
            budgetCountsShareWatchers = budgetCountsShareWatchers,
        )
        controller.startCall(ElementCallData(roomId = A_ROOM_ID, isAudioCall = false, isStartingCall = true))
        controller.setMicrophonePermissionGranted(true)
        runCurrent()
        val rtcCall = rtcClient.lastCall!!
        rtcCall.members.value = listOf(
            MatrixRtcMembership(memberId = rtcCall.memberId, userId = ME, deviceId = "MYDEVICE", application = "m.call"),
            MatrixRtcMembership(memberId = ADA_MEMBER_ID, userId = ADA, deviceId = "ADADEVICE", application = "m.call"),
            MatrixRtcMembership(memberId = BEN_MEMBER_ID, userId = BEN, deviceId = "BENDEVICE", application = "m.call"),
        )
        val session = rtcCall.lastMediaSession!!
        session.tiles.value = aWindowedRoster(
            aTile(ADA_MEMBER_ID, MatrixRtcTileKind.SCREEN_SHARE, userId = ADA),
            aTile(ADA_MEMBER_ID, userId = ADA),
            aTile(BEN_MEMBER_ID, userId = BEN),
            detailFor = setOf(MatrixRtcTileId(ADA_MEMBER_ID, MatrixRtcTileKind.SCREEN_SHARE)),
        )
        runCurrent()
        return Triple(controller, rtcCall, session)
    }
}
