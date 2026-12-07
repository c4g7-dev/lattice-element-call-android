/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.voice

import com.google.common.truth.Truth.assertThat
import io.element.android.call.api.ElementCallPushToTalkSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** Lattice: push to talk, as the desktop's `pushToTalk.ts`: held, the release delay, each source on its own. */
@OptIn(ExperimentalCoroutinesApi::class)
class PushToTalkTest {
    private val button = ElementCallPushToTalkSource.BUTTON
    private val key = ElementCallPushToTalkSource.KEY

    @Test
    fun `a press transmits at once, and a release after the delay`() = runTest {
        val pushToTalk = pushToTalk(delayMs = 200)
        assertThat(pushToTalk.isTransmitting.value).isFalse()

        pushToTalk.press(button)
        assertThat(pushToTalk.isTransmitting.value).isTrue()

        pushToTalk.release(button)
        advanceTimeBy(199)
        runCurrent()
        assertThat(pushToTalk.isTransmitting.value).isTrue()
        advanceTimeBy(1)
        runCurrent()
        assertThat(pushToTalk.isTransmitting.value).isFalse()
    }

    @Test
    fun `no delay lets go at once`() = runTest {
        val pushToTalk = pushToTalk(delayMs = 0)
        pushToTalk.press(button)
        pushToTalk.release(button)
        assertThat(pushToTalk.isTransmitting.value).isFalse()
    }

    @Test
    fun `a press within the delay carries on without a gap`() = runTest {
        val pushToTalk = pushToTalk(delayMs = 200)
        // Collected as each value comes, so a moment of silence between the two would show.
        val seen = mutableListOf<Boolean>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { pushToTalk.isTransmitting.collect { seen += it } }
        pushToTalk.press(button)
        pushToTalk.release(button)
        advanceTimeBy(150)
        pushToTalk.press(button)
        advanceTimeBy(500)
        runCurrent()

        assertThat(pushToTalk.isTransmitting.value).isTrue()
        assertThat(seen).containsExactly(false, true).inOrder()
    }

    @Test
    fun `each source is held on its own, and the last one let go starts the delay`() = runTest {
        val pushToTalk = pushToTalk(delayMs = 200)
        pushToTalk.press(button)
        pushToTalk.press(key)
        pushToTalk.release(button)
        advanceTimeBy(1_000)
        runCurrent()
        assertThat(pushToTalk.isTransmitting.value).isTrue()
        assertThat(pushToTalk.isHeld(key)).isTrue()
        assertThat(pushToTalk.isHeld(button)).isFalse()

        pushToTalk.release(key)
        advanceTimeBy(200)
        runCurrent()
        assertThat(pushToTalk.isTransmitting.value).isFalse()
        assertThat(pushToTalk.isHeld()).isFalse()
    }

    @Test
    fun `letting go of what was not held changes nothing`() = runTest {
        val pushToTalk = pushToTalk(delayMs = 0)
        pushToTalk.press(button)
        pushToTalk.release(key)
        assertThat(pushToTalk.isTransmitting.value).isTrue()
    }

    @Test
    fun `the delay is read at each release, as the settings have it then`() = runTest {
        var delayMs = 200
        val pushToTalk = PushToTalk(backgroundScope) { delayMs }
        pushToTalk.press(button)
        delayMs = 600
        pushToTalk.release(button)
        advanceTimeBy(599)
        runCurrent()
        assertThat(pushToTalk.isTransmitting.value).isTrue()
        advanceTimeBy(1)
        runCurrent()
        assertThat(pushToTalk.isTransmitting.value).isFalse()
    }

    @Test
    fun `a delay past a second is held to one`() = runTest {
        val pushToTalk = pushToTalk(delayMs = 5_000)
        pushToTalk.press(button)
        pushToTalk.release(button)
        advanceTimeBy(1_000)
        runCurrent()
        assertThat(pushToTalk.isTransmitting.value).isFalse()
    }

    @Test
    fun `losing the window lets go of everything, with the delay`() = runTest {
        val pushToTalk = pushToTalk(delayMs = 200)
        pushToTalk.press(button)
        pushToTalk.press(key)
        pushToTalk.releaseAll()
        assertThat(pushToTalk.isHeld()).isFalse()
        assertThat(pushToTalk.isTransmitting.value).isTrue()
        advanceTimeBy(200)
        runCurrent()
        assertThat(pushToTalk.isTransmitting.value).isFalse()
    }

    @Test
    fun `a reset stops at once, and the delay running then does nothing later`() = runTest {
        val pushToTalk = pushToTalk(delayMs = 200)
        pushToTalk.press(button)
        pushToTalk.release(button)
        pushToTalk.reset()
        assertThat(pushToTalk.isTransmitting.value).isFalse()

        pushToTalk.press(key)
        advanceTimeBy(1_000)
        runCurrent()
        assertThat(pushToTalk.isTransmitting.value).isTrue()
    }

    private fun TestScope.pushToTalk(delayMs: Int) = PushToTalk(backgroundScope) { delayMs }
}
