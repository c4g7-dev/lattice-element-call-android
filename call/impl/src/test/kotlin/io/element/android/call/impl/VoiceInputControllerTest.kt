/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl

import com.google.common.truth.Truth.assertThat
import io.element.android.call.api.ElementCallConnection
import io.element.android.call.api.ElementCallData
import io.element.android.call.api.ElementCallInputMode
import io.element.android.call.api.ElementCallNoiseSuppression
import io.element.android.call.api.ElementCallOptions
import io.element.android.call.api.ElementCallPushToTalkSource
import io.element.android.call.api.ElementCallRoomContext
import io.element.android.call.api.ElementCallVoiceInput
import io.element.android.call.api.analytics.NoOpElementCallAnalytics
import io.element.android.call.api.rtc.MatrixRtcInputProcessing
import io.element.android.call.api.rtc.MatrixRtcLocalState
import io.element.android.call.api.rtc.MatrixRtcVoiceGate
import io.element.android.call.api.rtc.MatrixRtcVoiceMeter
import io.element.android.call.impl.audio.CallSoundEffect
import io.element.android.call.test.A_ROOM_ID
import io.element.android.call.test.A_USER_ID
import io.element.android.call.test.FakeElementCallLifecycleListener
import io.element.android.call.test.FakeElementCallPreferencesStore
import io.element.android.call.test.FakeElementCallRoomContextProvider
import io.element.android.call.test.FakeMatrixRtcClient
import io.element.android.call.test.FakeMatrixRtcMediaSession
import io.element.android.call.test.aTile
import io.element.android.call.test.audio.FakeAudioFocus
import io.element.android.call.test.audio.FakeCallAudioDeviceController
import io.element.android.call.tests.testutils.WarmUpRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

/**
 * Lattice: voice activity, push to talk and the phone's processing as the call carries them, the desktop's voice engine's: the
 * real controller over the fakes, as `CallSettingsTest`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class VoiceInputControllerTest {
    @get:Rule val warmUpRule = WarmUpRule()

    private val pushToTalk = ElementCallVoiceInput.DEFAULT.copy(mode = ElementCallInputMode.PUSH_TO_TALK)

    @Test
    fun `the gate and the phone's processing are set as media connects, before anything is sent`() = runTest {
        val rtcClient = FakeMatrixRtcClient()
        val controller = createController(rtcClient = rtcClient)
        joinFully(controller)
        val session = session(rtcClient)

        assertThat(session.voiceGates.first()).isEqualTo(MatrixRtcVoiceGate.DEFAULT)
        assertThat(session.inputProcessings.first()).isEqualTo(MatrixRtcInputProcessing.DEFAULT)
        assertThat(controller.state.value?.isPushToTalkTransmitting).isFalse()
    }

    @Test
    fun `a sensitivity changed during the call reaches the gate at once`() = runTest {
        val rtcClient = FakeMatrixRtcClient()
        val controller = createController(rtcClient = rtcClient)
        joinFully(controller)

        controller.setVoiceInput(ElementCallVoiceInput.DEFAULT.copy(isSensitivityAutomatic = false, sensitivityDb = -35))
        runCurrent()

        assertThat(session(rtcClient).voiceGates.last())
            .isEqualTo(MatrixRtcVoiceGate(isPushToTalk = false, isThresholdAutomatic = false, thresholdDb = -35f, isTransmitting = false))
        assertThat(controller.preferences.value.voiceInput.sensitivityDb).isEqualTo(-35)
    }

    @Test
    fun `the phone's processing follows the settings, and only a change is sent`() = runTest {
        val rtcClient = FakeMatrixRtcClient()
        val controller = createController(rtcClient = rtcClient)
        joinFully(controller)
        val session = session(rtcClient)
        val before = session.inputProcessings.size

        controller.setVoiceInput(ElementCallVoiceInput.DEFAULT.copy(noiseSuppression = ElementCallNoiseSuppression.OFF))
        runCurrent()
        controller.setVoiceInput(ElementCallVoiceInput.DEFAULT.copy(noiseSuppression = ElementCallNoiseSuppression.OFF, sensitivityDb = -60))
        runCurrent()

        assertThat(session.inputProcessings.drop(before))
            .containsExactly(MatrixRtcInputProcessing(noiseSuppression = false, echoCancellation = true, autoGainControl = true))
    }

    @Test
    fun `push to talk transmits while held and for the release delay, and says so`() = runTest {
        val rtcClient = FakeMatrixRtcClient()
        val platform = FakeElementCallPlatform()
        val controller = createController(rtcClient = rtcClient, platform = platform, voiceInput = pushToTalk)
        joinFully(controller)
        val session = session(rtcClient)
        assertThat(session.voiceGates.last().isPushToTalk).isTrue()
        assertThat(session.voiceGates.last().isTransmitting).isFalse()

        controller.setPushToTalkHeld(ElementCallPushToTalkSource.BUTTON, true)
        runCurrent()
        assertThat(controller.state.value?.isPushToTalkTransmitting).isTrue()
        assertThat(session.voiceGates.last().isTransmitting).isTrue()
        assertThat(platform.pushToTalkSounds()).containsExactly(CallSoundEffect.PUSH_TO_TALK_ON)

        controller.setPushToTalkHeld(ElementCallPushToTalkSource.BUTTON, false)
        advanceTimeBy(199)
        runCurrent()
        assertThat(controller.state.value?.isPushToTalkTransmitting).isTrue()
        advanceTimeBy(1)
        runCurrent()
        assertThat(controller.state.value?.isPushToTalkTransmitting).isFalse()
        assertThat(session.voiceGates.last().isTransmitting).isFalse()
        assertThat(platform.pushToTalkSounds())
            .containsExactly(CallSoundEffect.PUSH_TO_TALK_ON, CallSoundEffect.PUSH_TO_TALK_OFF)
            .inOrder()
    }

    @Test
    fun `the key and the button are held on their own`() = runTest {
        val controller = createController(voiceInput = pushToTalk.copy(pushToTalkReleaseDelayMs = 0))
        joinFully(controller)

        controller.setPushToTalkHeld(ElementCallPushToTalkSource.KEY, true)
        controller.setPushToTalkHeld(ElementCallPushToTalkSource.BUTTON, true)
        controller.setPushToTalkHeld(ElementCallPushToTalkSource.KEY, false)
        runCurrent()
        assertThat(controller.state.value?.isPushToTalkTransmitting).isTrue()

        controller.setPushToTalkHeld(ElementCallPushToTalkSource.BUTTON, false)
        runCurrent()
        assertThat(controller.state.value?.isPushToTalkTransmitting).isFalse()
    }

    @Test
    fun `muted or deafened, holding push to talk sends nothing and plays nothing`() = runTest {
        val rtcClient = FakeMatrixRtcClient()
        val platform = FakeElementCallPlatform()
        val controller = createController(rtcClient = rtcClient, platform = platform, voiceInput = pushToTalk)
        joinFully(controller)
        controller.setMicrophoneMuted(true)
        runCurrent()

        controller.setPushToTalkHeld(ElementCallPushToTalkSource.BUTTON, true)
        runCurrent()
        assertThat(controller.state.value?.isPushToTalkTransmitting).isFalse()
        assertThat(session(rtcClient).voiceGates.last().isTransmitting).isFalse()
        // The key never unmutes: the mute is the user's.
        assertThat(controller.state.value?.isMicrophoneMuted).isTrue()

        controller.setMicrophoneMuted(false)
        controller.setDeafened(true)
        runCurrent()
        assertThat(controller.state.value?.isPushToTalkTransmitting).isFalse()
        assertThat(platform.pushToTalkSounds()).isEmpty()
    }

    @Test
    fun `push to talk's sounds stay quiet when switched off`() = runTest {
        val platform = FakeElementCallPlatform()
        val controller = createController(platform = platform, voiceInput = pushToTalk.copy(playsPushToTalkSounds = false, pushToTalkReleaseDelayMs = 0))
        joinFully(controller)

        controller.setPushToTalkHeld(ElementCallPushToTalkSource.BUTTON, true)
        runCurrent()
        controller.setPushToTalkHeld(ElementCallPushToTalkSource.BUTTON, false)
        runCurrent()

        assertThat(platform.pushToTalkSounds()).isEmpty()
    }

    @Test
    fun `a press with voice activity is nobody's, and does not transmit once push to talk is chosen`() = runTest {
        val rtcClient = FakeMatrixRtcClient()
        val controller = createController(rtcClient = rtcClient)
        joinFully(controller)

        controller.setPushToTalkHeld(ElementCallPushToTalkSource.KEY, true)
        runCurrent()
        controller.setVoiceInput(pushToTalk)
        runCurrent()

        assertThat(controller.state.value?.isPushToTalkTransmitting).isFalse()
        assertThat(session(rtcClient).voiceGates.last().isTransmitting).isFalse()
    }

    @Test
    fun `leaving push to talk while it is held lets go at once`() = runTest {
        val platform = FakeElementCallPlatform()
        val controller = createController(platform = platform, voiceInput = pushToTalk)
        joinFully(controller)
        controller.setPushToTalkHeld(ElementCallPushToTalkSource.BUTTON, true)
        runCurrent()

        controller.setVoiceInput(ElementCallVoiceInput.DEFAULT)
        runCurrent()
        assertThat(controller.state.value?.isPushToTalkTransmitting).isFalse()
        // Said in push to talk only: voice activity has no sound for it.
        assertThat(platform.pushToTalkSounds()).containsExactly(CallSoundEffect.PUSH_TO_TALK_ON)

        // Back in push to talk, nothing is held.
        controller.setVoiceInput(pushToTalk)
        advanceTimeBy(1_000)
        runCurrent()
        assertThat(controller.state.value?.isPushToTalkTransmitting).isFalse()
    }

    @Test
    fun `our tile is shown speaking only while the gate lets the voice through`() = runTest {
        val rtcClient = FakeMatrixRtcClient()
        val controller = createController(rtcClient = rtcClient)
        joinFully(controller)
        val session = session(rtcClient)
        session.localState.value = MatrixRtcLocalState(tile = aTile(session.localMemberId, userId = A_USER_ID, isSpeaking = true), isScreenSharing = false)
        session.isVoiceGateOpen.value = false
        runCurrent()
        assertThat(controller.state.value?.ownTile?.isSpeaking).isFalse()
        assertThat(controller.state.value?.isVoiceGateOpen).isFalse()

        session.isVoiceGateOpen.value = true
        runCurrent()
        assertThat(controller.state.value?.ownTile?.isSpeaking).isTrue()
        assertThat(controller.state.value?.isVoiceGateOpen).isTrue()

        // Closed again: the server's flag lags; the ring goes with the gate.
        session.isVoiceGateOpen.value = false
        runCurrent()
        assertThat(controller.state.value?.ownTile?.isSpeaking).isFalse()
    }

    @Test
    fun `the meter is the call's during a call, and a capture of its own outside one`() = runTest {
        val rtcClient = FakeMatrixRtcClient()
        val platform = FakeElementCallPlatform()
        val controller = createController(rtcClient = rtcClient, platform = platform)
        val readings = mutableListOf<MatrixRtcVoiceMeter?>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { controller.voiceMeter().collect { readings += it } }
        val own = MatrixRtcVoiceMeter(levelDb = -70f, isOpen = false, thresholdDb = -46f, noiseFloorDb = -60f)
        platform.voiceMeterReadings.value = own
        runCurrent()
        assertThat(readings.last()).isEqualTo(own)
        assertThat(platform.voiceMeterInput).isEqualTo(ElementCallVoiceInput.DEFAULT)

        joinFully(controller)
        val call = MatrixRtcVoiceMeter(levelDb = -30f, isOpen = true, thresholdDb = -44f, noiseFloorDb = -58f)
        session(rtcClient).voiceMeter.value = call
        runCurrent()
        assertThat(readings.last()).isEqualTo(call)

        controller.hangUp()
        runCurrent()
        assertThat(readings.last()).isEqualTo(own)
    }

    @Test
    fun `with no call, a press is nobody's`() = runTest {
        val controller = createController(voiceInput = pushToTalk)
        controller.hangUp()
        runCurrent()
        controller.setPushToTalkHeld(ElementCallPushToTalkSource.BUTTON, true)
        runCurrent()
        controller.startCall(ElementCallData(roomId = A_ROOM_ID, isAudioCall = true, isStartingCall = true))
        joinFully(controller)
        assertThat(controller.state.first { it != null }?.isPushToTalkTransmitting).isFalse()
    }

    private fun session(rtcClient: FakeMatrixRtcClient): FakeMatrixRtcMediaSession = rtcClient.lastCall?.lastMediaSession!!

    /** Push to talk's sounds among the call's, the join chime and the mute cues left out. */
    private fun FakeElementCallPlatform.pushToTalkSounds(): List<CallSoundEffect> = soundEffectRenderers.single().played
        .filter { it == CallSoundEffect.PUSH_TO_TALK_ON || it == CallSoundEffect.PUSH_TO_TALK_OFF }

    private fun TestScope.joinFully(controller: DefaultElementCallController) {
        controller.setMicrophonePermissionGranted(true)
        runCurrent()
        assertThat(controller.state.value?.connection).isEqualTo(ElementCallConnection.Connected)
    }

    private fun TestScope.createController(
        rtcClient: FakeMatrixRtcClient = FakeMatrixRtcClient(),
        platform: FakeElementCallPlatform = FakeElementCallPlatform(),
        voiceInput: ElementCallVoiceInput = ElementCallVoiceInput.DEFAULT,
    ): DefaultElementCallController {
        val controller = DefaultElementCallController(
            scope = backgroundScope,
            platform = platform,
            rtcClient = rtcClient,
            audioDeviceController = FakeCallAudioDeviceController(),
            audioFocus = FakeAudioFocus(requestAudioFocusResult = {}, releaseAudioFocusResult = {}),
            lifecycleListener = FakeElementCallLifecycleListener(),
            roomContextProvider = FakeElementCallRoomContextProvider(
                roomContext = ElementCallRoomContext(displayName = "A room", isDm = false, members = emptyMap()),
            ),
            options = ElementCallOptions(),
            preferencesStore = FakeElementCallPreferencesStore().apply { this.voiceInput = voiceInput },
            analytics = NoOpElementCallAnalytics,
        )
        controller.startCall(ElementCallData(roomId = A_ROOM_ID, isAudioCall = true, isStartingCall = true))
        runCurrent()
        return controller
    }
}
