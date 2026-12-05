/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.call.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import io.element.android.call.api.rtc.MatrixRtcScreenShareOptions
import io.element.android.call.api.rtc.MatrixRtcScreenSharePreset
import io.element.android.call.tests.testutils.EventsRecorder
import io.element.android.call.tests.testutils.robolectric.RobolectricTest
import org.junit.Test

/** Lattice: the share sheet's presets and its line about the server, as the desktop's dialog has them. */
class ElementCallScreenShareSheetTest : RobolectricTest() {
    @Test
    fun `a preset sets the resolution and the frame rate, and keeps the audio`() = runAndroidComposeUiTest<ComponentActivity> {
        val events = EventsRecorder<ElementCallScreenEvent>(expectEvents = true)
        val options = MatrixRtcScreenShareOptions(maxEdge = 2560, framesPerSecond = 30, sharesDeviceAudio = false, audioBitrate = 128_000)
        setContent {
            ElementCallScreenShareContent(state = anElementCallScreenState(screenShare = options, eventSink = events), isDeviceAudioSupported = true)
        }

        onNodeWithTag(ElementCallTestTags.screenSharePreset(MatrixRtcScreenSharePreset.TEXT)).assertIsSelected()
        onNodeWithTag(ElementCallTestTags.screenSharePreset(MatrixRtcScreenSharePreset.MOTION)).assertIsNotSelected().performClick()

        events.assertSingle(
            ElementCallScreenEvent.SetScreenShareOptions(
                MatrixRtcScreenShareOptions(maxEdge = 1920, framesPerSecond = 60, sharesDeviceAudio = false, audioBitrate = 128_000),
            ),
        )
    }

    @Test
    fun `a resolution and a frame rate chosen apart tick no preset`() = runAndroidComposeUiTest<ComponentActivity> {
        val options = MatrixRtcScreenShareOptions(maxEdge = 1920, framesPerSecond = 30, sharesDeviceAudio = true)
        setContent {
            ElementCallScreenShareContent(state = anElementCallScreenState(screenShare = options), isDeviceAudioSupported = true)
        }

        MatrixRtcScreenSharePreset.entries.forEach { onNodeWithTag(ElementCallTestTags.screenSharePreset(it)).assertIsNotSelected() }
        onNodeWithText(activity!!.getString(R.string.element_call_screen_share_options_preset_custom_description)).assertIsDisplayed()
    }

    @Test
    fun `the server's hold is said only where there is one`() = runAndroidComposeUiTest<ComponentActivity> {
        var limit: Long? by mutableStateOf(null)
        setContent {
            ElementCallScreenShareContent(state = anElementCallScreenState(screenShareServerLimitBps = limit), isDeviceAudioSupported = true)
        }
        onAllNodesWithTag(ElementCallTestTags.SCREEN_SHARE_SERVER_LIMIT).assertCountEquals(0)

        limit = 2_500_000
        onNodeWithTag(ElementCallTestTags.SCREEN_SHARE_SERVER_LIMIT).performScrollTo().assertIsDisplayed()
        onNodeWithText("Limited by the server to 2.5 Mbps").assertIsDisplayed()
    }
}
