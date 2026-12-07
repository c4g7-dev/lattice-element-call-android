/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import io.element.android.call.api.ElementCallInputMode
import io.element.android.call.api.ElementCallNoiseSuppression
import io.element.android.call.api.ElementCallPushToTalkKey
import io.element.android.call.api.ElementCallVoiceInput
import io.element.android.call.tests.testutils.robolectric.RobolectricTest
import org.junit.Test

/** Lattice: the voice settings survive from one run of the app to the next, and the call's Preferences and the app's share them. */
class VoiceInputStoreTest : RobolectricTest() {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private val changed = ElementCallVoiceInput(
        mode = ElementCallInputMode.PUSH_TO_TALK,
        isSensitivityAutomatic = false,
        sensitivityDb = -37,
        pushToTalkKey = ElementCallPushToTalkKey.VOLUME_DOWN,
        pushToTalkReleaseDelayMs = 350,
        playsPushToTalkSounds = false,
        noiseSuppression = ElementCallNoiseSuppression.OFF,
        isEchoCancellationEnabled = false,
        isAutoGainControlEnabled = false,
    )

    @Test
    fun `nothing kept is the desktop's defaults`() {
        assertThat(DefaultElementCallPreferencesStore(context).voiceInput).isEqualTo(ElementCallVoiceInput.DEFAULT)
        assertThat(StoredElementCallPreferences(DefaultElementCallPreferencesStore(context)).value.value.voiceInput).isEqualTo(ElementCallVoiceInput.DEFAULT)
    }

    @Test
    fun `every setting written is read by a store made later`() {
        DefaultElementCallPreferencesStore(context).voiceInput = changed
        assertThat(DefaultElementCallPreferencesStore(context).voiceInput).isEqualTo(changed)
        assertThat(StoredElementCallPreferences(DefaultElementCallPreferencesStore(context)).value.value.voiceInput).isEqualTo(changed)
    }

    @Test
    fun `a value out of range is kept within it`() {
        val stored = StoredElementCallPreferences(DefaultElementCallPreferencesStore(context))
        val kept = stored.setVoiceInput(changed.copy(sensitivityDb = 40, pushToTalkReleaseDelayMs = 90_000))
        assertThat(kept.sensitivityDb).isEqualTo(0)
        assertThat(kept.pushToTalkReleaseDelayMs).isEqualTo(1_000)
        assertThat(DefaultElementCallPreferencesStore(context).voiceInput).isEqualTo(kept)
    }

    @Test
    fun `a value no longer known reads as the default`() {
        context.getSharedPreferences(DefaultElementCallPreferencesStore.FILE_NAME, Context.MODE_PRIVATE).edit()
            .putString("input_mode", "WALKIE_TALKIE")
            .putString("noise_suppression", "STRONG")
            .commit()
        val input = DefaultElementCallPreferencesStore(context).voiceInput
        assertThat(input.mode).isEqualTo(ElementCallInputMode.VOICE_ACTIVITY)
        assertThat(input.noiseSuppression).isEqualTo(ElementCallNoiseSuppression.STANDARD)
    }
}
