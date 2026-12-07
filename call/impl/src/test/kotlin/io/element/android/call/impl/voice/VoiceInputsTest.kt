/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.voice

import com.google.common.truth.Truth.assertThat
import io.element.android.call.api.ElementCallInputMode
import io.element.android.call.api.ElementCallNoiseSuppression
import io.element.android.call.api.ElementCallPushToTalkKey
import io.element.android.call.api.ElementCallVoiceInput
import io.element.android.call.api.rtc.MatrixRtcInputProcessing
import io.element.android.call.api.rtc.MatrixRtcVoiceGate
import io.element.android.call.test.aTile
import org.junit.Test

/** Lattice: the voice settings as the call uses them, and our own tile speaking through the gate. */
class VoiceInputsTest {
    private val pushToTalk = ElementCallVoiceInput.DEFAULT.copy(mode = ElementCallInputMode.PUSH_TO_TALK)

    @Test
    fun `nothing changed is the desktop's defaults`() {
        val input = ElementCallVoiceInput.DEFAULT
        assertThat(input.mode).isEqualTo(ElementCallInputMode.VOICE_ACTIVITY)
        assertThat(input.isSensitivityAutomatic).isTrue()
        assertThat(input.sensitivityDb).isEqualTo(-50)
        assertThat(input.pushToTalkKey).isEqualTo(ElementCallPushToTalkKey.NONE)
        assertThat(input.pushToTalkReleaseDelayMs).isEqualTo(200)
        assertThat(input.playsPushToTalkSounds).isTrue()
        assertThat(input.noiseSuppression).isEqualTo(ElementCallNoiseSuppression.STANDARD)
        assertThat(input.isEchoCancellationEnabled).isTrue()
        assertThat(input.isAutoGainControlEnabled).isTrue()
    }

    @Test
    fun `a value out of range is brought within it`() {
        val input = ElementCallVoiceInput.DEFAULT.copy(sensitivityDb = 12, pushToTalkReleaseDelayMs = -5).normalized()
        assertThat(input.sensitivityDb).isEqualTo(0)
        assertThat(input.pushToTalkReleaseDelayMs).isEqualTo(0)
        assertThat(ElementCallVoiceInput.DEFAULT.copy(sensitivityDb = -300, pushToTalkReleaseDelayMs = 4_000).normalized())
            .isEqualTo(ElementCallVoiceInput.DEFAULT.copy(sensitivityDb = -100, pushToTalkReleaseDelayMs = 1_000))
    }

    @Test
    fun `push to talk transmits while held, never muted or deafened`() {
        assertThat(pushToTalkTransmits(isTransmitting = true, isMicrophoneOn = true, isDeafened = false)).isTrue()
        assertThat(pushToTalkTransmits(isTransmitting = false, isMicrophoneOn = true, isDeafened = false)).isFalse()
        assertThat(pushToTalkTransmits(isTransmitting = true, isMicrophoneOn = false, isDeafened = false)).isFalse()
        assertThat(pushToTalkTransmits(isTransmitting = true, isMicrophoneOn = true, isDeafened = true)).isFalse()
    }

    @Test
    fun `the gate follows the settings, and transmits only in push to talk`() {
        val manual = ElementCallVoiceInput.DEFAULT.copy(isSensitivityAutomatic = false, sensitivityDb = -42)
        assertThat(manual.toVoiceGate(isTransmitting = true))
            .isEqualTo(MatrixRtcVoiceGate(isPushToTalk = false, isThresholdAutomatic = false, thresholdDb = -42f, isTransmitting = false))
        assertThat(pushToTalk.toVoiceGate(isTransmitting = true))
            .isEqualTo(MatrixRtcVoiceGate(isPushToTalk = true, isThresholdAutomatic = true, thresholdDb = -50f, isTransmitting = true))
    }

    @Test
    fun `the phone's processing follows the settings`() {
        assertThat(ElementCallVoiceInput.DEFAULT.toInputProcessing()).isEqualTo(MatrixRtcInputProcessing.DEFAULT)
        val none = ElementCallVoiceInput.DEFAULT.copy(
            noiseSuppression = ElementCallNoiseSuppression.OFF,
            isEchoCancellationEnabled = false,
            isAutoGainControlEnabled = false,
        )
        assertThat(none.toInputProcessing())
            .isEqualTo(MatrixRtcInputProcessing(noiseSuppression = false, echoCancellation = false, autoGainControl = false))
    }

    @Test
    fun `push to talk's sounds play only in push to talk, with the sounds on`() {
        assertThat(pushToTalk.saysPushToTalk()).isTrue()
        assertThat(pushToTalk.copy(playsPushToTalkSounds = false).saysPushToTalk()).isFalse()
        assertThat(ElementCallVoiceInput.DEFAULT.saysPushToTalk()).isFalse()
    }

    @Test
    fun `our tile speaks only while the gate lets the voice through`() {
        val speaking = aTile("me", isSpeaking = true)
        assertThat(speaking.speakingThroughGate(isGateOpen = true).isSpeaking).isTrue()
        assertThat(speaking.speakingThroughGate(isGateOpen = false).isSpeaking).isFalse()
        // The gate never makes anyone speak.
        assertThat(aTile("me", isSpeaking = false).speakingThroughGate(isGateOpen = true).isSpeaking).isFalse()
    }
}
