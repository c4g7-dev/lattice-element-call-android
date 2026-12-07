/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.google.common.truth.Truth.assertThat
import io.element.android.call.api.ElementCallInputMode
import io.element.android.call.api.ElementCallVoiceInput
import io.element.android.call.test.FakeElementCallController
import io.element.android.call.tests.testutils.robolectric.RobolectricTest
import org.junit.Rule
import org.junit.Test

/** Lattice: the voice settings of the Preferences sheet: the meter read only while shown, and each change sent. */
class ElementCallVoiceSettingsTest : RobolectricTest() {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `the meter reads the microphone only while the sensitivity is shown`() {
        val controller = FakeElementCallController()
        val voiceMeter = controller.voiceMeter()
        var input by mutableStateOf(ElementCallVoiceInput.DEFAULT)
        var isShown by mutableStateOf(true)
        rule.setContent {
            if (isShown) Scrolling { ElementCallVoiceSettings(input = input, voiceMeter = voiceMeter, onChange = { input = it }) }
        }
        rule.onNodeWithTag(ElementCallTestTags.PREFERENCES_VOICE_METER).assertIsDisplayed()
        rule.runOnIdle { assertThat(controller.voiceMeterCollectors).isEqualTo(1) }

        // Push to talk shows no meter, so nothing reads the microphone for it.
        rule.onNodeWithTag(ElementCallTestTags.preferencesInputMode(ElementCallInputMode.PUSH_TO_TALK)).performClick()
        rule.runOnIdle {
            assertThat(input.mode).isEqualTo(ElementCallInputMode.PUSH_TO_TALK)
            assertThat(controller.voiceMeterCollectors).isEqualTo(0)
        }
        rule.onNodeWithTag(ElementCallTestTags.PREFERENCES_RELEASE_DELAY).performScrollTo().assertIsDisplayed()

        rule.runOnIdle { input = ElementCallVoiceInput.DEFAULT }
        rule.runOnIdle { assertThat(controller.voiceMeterCollectors).isEqualTo(1) }
        rule.runOnIdle { isShown = false }
        rule.runOnIdle { assertThat(controller.voiceMeterCollectors).isEqualTo(0) }
    }

    @Test
    fun `the slider is there only for a hand-set sensitivity`() {
        var input by mutableStateOf(ElementCallVoiceInput.DEFAULT)
        val voiceMeter = FakeElementCallController().voiceMeter()
        rule.setContent { Scrolling { ElementCallVoiceSettings(input = input, voiceMeter = voiceMeter, onChange = { input = it }) } }
        rule.onNodeWithTag(ElementCallTestTags.PREFERENCES_SENSITIVITY).assertDoesNotExist()

        rule.onNodeWithTag(ElementCallTestTags.PREFERENCES_AUTO_SENSITIVITY).performClick()
        rule.runOnIdle { assertThat(input.isSensitivityAutomatic).isFalse() }
        rule.onNodeWithTag(ElementCallTestTags.PREFERENCES_SENSITIVITY).assertIsDisplayed()
    }

    @Composable
    private fun Scrolling(content: @Composable () -> Unit) {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) { content() }
    }
}
