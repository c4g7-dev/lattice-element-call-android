/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.audio

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ScreenShareSoundPolicyTest {
    @Test
    fun `a share starting plays, as the count rises from none`() {
        val policy = ScreenShareSoundPolicy()
        assertThat(policy.shouldPlay(count = 0, atMs = 0, isDeafened = false)).isFalse()
        assertThat(policy.shouldPlay(count = 1, atMs = 1_000, isDeafened = false)).isTrue()
        // The same count again, or a share stopping: nothing, as on the desktop.
        assertThat(policy.shouldPlay(count = 1, atMs = 5_000, isDeafened = false)).isFalse()
        assertThat(policy.shouldPlay(count = 0, atMs = 6_000, isDeafened = false)).isFalse()
        assertThat(policy.shouldPlay(count = 1, atMs = 7_000, isDeafened = false)).isTrue()
    }

    @Test
    fun `shares already running when we join are announced, once`() {
        val policy = ScreenShareSoundPolicy()
        assertThat(policy.shouldPlay(count = 2, atMs = 0, isDeafened = false)).isTrue()
    }

    @Test
    fun `shares starting close together make one sound`() {
        val policy = ScreenShareSoundPolicy()
        assertThat(policy.shouldPlay(count = 1, atMs = 10_000, isDeafened = false)).isTrue()
        assertThat(policy.shouldPlay(count = 2, atMs = 10_000 + ScreenShareSoundPolicy.SOUND_LENGTH_MS - 1, isDeafened = false)).isFalse()
        assertThat(policy.shouldPlay(count = 3, atMs = 10_000 + ScreenShareSoundPolicy.SOUND_LENGTH_MS, isDeafened = false)).isTrue()
    }

    @Test
    fun `deafened the count follows without a sound, and nothing is owed afterwards`() {
        val policy = ScreenShareSoundPolicy()
        assertThat(policy.shouldPlay(count = 1, atMs = 0, isDeafened = true)).isFalse()
        // Not throttled by a sound that was never played.
        assertThat(policy.shouldPlay(count = 1, atMs = 100, isDeafened = false)).isFalse()
        assertThat(policy.shouldPlay(count = 2, atMs = 200, isDeafened = false)).isTrue()
    }

    @Test
    fun `silenced for good once the call has ended`() {
        val policy = ScreenShareSoundPolicy()
        policy.silence()
        assertThat(policy.shouldPlay(count = 1, atMs = 0, isDeafened = false)).isFalse()
    }
}
