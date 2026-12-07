/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.ui

import android.view.KeyEvent
import com.google.common.truth.Truth.assertThat
import io.element.android.call.api.ElementCallInputMode
import io.element.android.call.api.ElementCallPushToTalkKey
import io.element.android.call.api.ElementCallVoiceInput
import org.junit.Test

/** Lattice: push to talk's volume key, as the call screen decides it: never a key it was not given. */
class PushToTalkKeyActionTest {
    private val volumeDown = ElementCallVoiceInput.DEFAULT.copy(mode = ElementCallInputMode.PUSH_TO_TALK, pushToTalkKey = ElementCallPushToTalkKey.VOLUME_DOWN)

    @Test
    fun `the key chosen is held from its first press to its release, its repeats taken`() {
        assertThat(action(KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.ACTION_DOWN)).isEqualTo(PushToTalkKeyAction.PRESS)
        assertThat(action(KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.ACTION_DOWN, repeatCount = 3)).isEqualTo(PushToTalkKeyAction.CONSUME)
        assertThat(action(KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.ACTION_UP)).isEqualTo(PushToTalkKeyAction.RELEASE)
    }

    @Test
    fun `the other volume key changes the volume`() {
        assertThat(action(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.ACTION_DOWN)).isEqualTo(PushToTalkKeyAction.PASS)
        assertThat(action(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.ACTION_DOWN, input = volumeDown.copy(pushToTalkKey = ElementCallPushToTalkKey.VOLUME_UP)))
            .isEqualTo(PushToTalkKeyAction.PRESS)
        assertThat(action(KeyEvent.KEYCODE_BACK, KeyEvent.ACTION_DOWN)).isEqualTo(PushToTalkKeyAction.PASS)
    }

    @Test
    fun `with no key, in voice activity or with no call, every key is left alone`() {
        val noKey = volumeDown.copy(pushToTalkKey = ElementCallPushToTalkKey.NONE)
        val voiceActivity = volumeDown.copy(mode = ElementCallInputMode.VOICE_ACTIVITY)
        for (keyCode in listOf(KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_UP)) {
            assertThat(action(keyCode, KeyEvent.ACTION_DOWN, input = noKey)).isEqualTo(PushToTalkKeyAction.PASS)
            assertThat(action(keyCode, KeyEvent.ACTION_DOWN, input = voiceActivity)).isEqualTo(PushToTalkKeyAction.PASS)
            assertThat(action(keyCode, KeyEvent.ACTION_DOWN, isCallRunning = false)).isEqualTo(PushToTalkKeyAction.PASS)
        }
    }

    private fun action(
        keyCode: Int,
        keyAction: Int,
        repeatCount: Int = 0,
        input: ElementCallVoiceInput = volumeDown,
        isCallRunning: Boolean = true,
    ) = pushToTalkKeyAction(keyCode = keyCode, action = keyAction, repeatCount = repeatCount, input = input, isCallRunning = isCallRunning)
}
