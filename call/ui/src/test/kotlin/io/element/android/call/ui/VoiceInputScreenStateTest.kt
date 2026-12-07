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
import io.element.android.call.api.ElementCallInputMode
import io.element.android.call.api.ElementCallPushToTalkSource
import io.element.android.call.api.ElementCallSnapshot
import io.element.android.call.api.ElementCallVoiceInput
import io.element.android.call.api.rtc.MatrixRtcVoiceMeter
import io.element.android.call.test.A_ROOM_ID
import io.element.android.call.test.FakeElementCallController
import io.element.android.call.tests.testutils.WarmUpRule
import io.element.android.call.tests.testutils.consumeItemsUntilPredicate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

/** Lattice: voice activity and push to talk as the call screen shows them, over [FakeElementCallController]. */
class VoiceInputScreenStateTest {
    @get:Rule val warmUpRule = WarmUpRule()

    private val pushToTalk = ElementCallVoiceInput.DEFAULT.copy(mode = ElementCallInputMode.PUSH_TO_TALK)

    @Test
    fun `the settings shown are the controller's, and a change goes to it`() = runTest {
        val controller = FakeElementCallController(initialState = aSnapshot())
        moleculeFlow(RecompositionMode.Immediate) { rememberElementCallScreenState(controller, aNavigator()) }.test {
            val state = awaitItem()
            assertThat(state.voiceInput).isEqualTo(ElementCallVoiceInput.DEFAULT)
            assertThat(state.showsPushToTalkButton).isFalse()

            state.eventSink(ElementCallScreenEvent.SetVoiceInput(pushToTalk))
            val changed = consumeItemsUntilPredicate { it.voiceInput == pushToTalk }.last()
            assertThat(controller.preferences.value.voiceInput).isEqualTo(pushToTalk)
            assertThat(changed.showsPushToTalkButton).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the hold-to-talk button presses and lets go of push to talk as the button`() = runTest {
        val controller = FakeElementCallController(initialState = aSnapshot())
        moleculeFlow(RecompositionMode.Immediate) { rememberElementCallScreenState(controller, aNavigator()) }.test {
            val state = awaitItem()
            state.eventSink(ElementCallScreenEvent.SetPushToTalkHeld(true))
            state.eventSink(ElementCallScreenEvent.SetPushToTalkHeld(false))
            assertThat(controller.pushToTalkCalls)
                .containsExactly(ElementCallPushToTalkSource.BUTTON to true, ElementCallPushToTalkSource.BUTTON to false)
                .inOrder()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `transmitting is the call's`() = runTest {
        val controller = FakeElementCallController(initialState = aSnapshot(isPushToTalkTransmitting = true))
        moleculeFlow(RecompositionMode.Immediate) { rememberElementCallScreenState(controller, aNavigator()) }.test {
            assertThat(awaitItem().isPushToTalkTransmitting).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the meter is read only by whoever shows it`() = runTest {
        val controller = FakeElementCallController(initialState = aSnapshot())
        moleculeFlow(RecompositionMode.Immediate) { rememberElementCallScreenState(controller, aNavigator()) }.test {
            val state = awaitItem()
            // The screen itself does not collect it: twenty readings a second would recompose it each time.
            assertThat(controller.voiceMeterCollectors).isEqualTo(0)

            val reading = MatrixRtcVoiceMeter(levelDb = -30f, isOpen = true, thresholdDb = -44f, noiseFloorDb = -58f)
            controller.voiceMeterReadings.value = reading
            assertThat(state.voiceMeter.first()).isEqualTo(reading)
            assertThat(controller.voiceMeterCollectors).isEqualTo(0)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the button says why holding it sends nothing`() {
        val input = pushToTalk
        assertThat(PushToTalkButtonLook.of(anElementCallScreenState(voiceInput = input))).isEqualTo(PushToTalkButtonLook.READY)
        assertThat(PushToTalkButtonLook.of(anElementCallScreenState(voiceInput = input, isPushToTalkTransmitting = true)))
            .isEqualTo(PushToTalkButtonLook.TALKING)
        assertThat(PushToTalkButtonLook.of(anElementCallScreenState(voiceInput = input, isMicrophoneMuted = true)))
            .isEqualTo(PushToTalkButtonLook.MUTED)
        assertThat(PushToTalkButtonLook.of(anElementCallScreenState(voiceInput = input, microphoneState = ElementCallMicrophoneState.BLOCKED)))
            .isEqualTo(PushToTalkButtonLook.MUTED)
        assertThat(PushToTalkButtonLook.of(anElementCallScreenState(voiceInput = input, isMicrophoneMuted = true, isDeafened = true)))
            .isEqualTo(PushToTalkButtonLook.DEAFENED)
    }

    @Test
    fun `the meter runs from -100 dB to 0 dB, as the desktop's`() {
        assertThat(meterFraction(-100f)).isEqualTo(0f)
        assertThat(meterFraction(-50f)).isEqualTo(0.5f)
        assertThat(meterFraction(0f)).isEqualTo(1f)
        assertThat(meterFraction(-120f)).isEqualTo(0f)
        assertThat(meterFraction(6f)).isEqualTo(1f)
        assertThat(meterFraction(Float.NEGATIVE_INFINITY)).isEqualTo(0f)
    }

    private fun aSnapshot(isPushToTalkTransmitting: Boolean = false) = ElementCallSnapshot(
        callData = ElementCallData(roomId = A_ROOM_ID, isAudioCall = true, isStartingCall = true),
        connection = ElementCallConnection.Connected,
        isMicrophonePermissionGranted = true,
        isPushToTalkTransmitting = isPushToTalkTransmitting,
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
