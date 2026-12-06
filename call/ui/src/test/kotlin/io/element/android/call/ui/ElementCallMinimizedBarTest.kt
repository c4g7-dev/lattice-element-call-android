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
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import com.google.common.truth.Truth.assertThat
import io.element.android.call.tests.testutils.EnsureCalledOnce
import io.element.android.call.tests.testutils.clickOnContentDescription
import io.element.android.call.tests.testutils.robolectric.RobolectricTest
import org.junit.Test

class ElementCallMinimizedBarTest : RobolectricTest() {
    /** Three things to tap: mute, hang up, and the bar itself to come back to the call. */
    @Test
    fun `the bar's buttons and body each call back once`() = runAndroidComposeUiTest<ComponentActivity> {
        val toggles = EnsureCalledOnce()
        val hangUps = EnsureCalledOnce()
        val expands = EnsureCalledOnce()
        setContent {
            ElementCallMinimizedBar(
                call = aCallSnapshot(roomName = "Paulina"),
                onToggleMicrophone = toggles,
                onHangUp = hangUps,
                onClick = expands,
            )
        }

        clickOnContentDescription(R.string.element_call_a11y_mute_microphone)
        clickOnContentDescription(R.string.element_call_a11y_hang_up)
        onNode(hasText("Paulina") and hasClickAction()).performClick()

        toggles.assertSuccess()
        hangUps.assertSuccess()
        expands.assertSuccess()
    }

    /** A muted call's button offers to unmute: the label is what the tap does, not what the state is. */
    @Test
    fun `a muted call offers to unmute`() = runAndroidComposeUiTest<ComponentActivity> {
        val toggles = EnsureCalledOnce()
        setContent {
            ElementCallMinimizedBar(
                call = aCallSnapshot(isMicrophoneMuted = true),
                onToggleMicrophone = toggles,
                onHangUp = {},
                onClick = {},
            )
        }

        clickOnContentDescription(R.string.element_call_a11y_unmute_microphone)

        toggles.assertSuccess()
    }

    /** Lattice: a refused microphone is drawn blocked, and its tap still reaches the bar's owner, which asks again. */
    @Test
    fun `a blocked microphone says so, and a missing one too`() = runAndroidComposeUiTest<ComponentActivity> {
        val toggles = EnsureCalledOnce()
        var call by mutableStateOf(aCallSnapshot().copy(isMicrophonePermissionRefused = true))
        setContent {
            ElementCallMinimizedBar(call = call, onToggleMicrophone = toggles, onHangUp = {}, onClick = {})
        }

        clickOnContentDescription(R.string.element_call_a11y_microphone_blocked)
        toggles.assertSuccess()

        call = aCallSnapshot().copy(hasMicrophone = false)
        val noDevice = activity!!.getString(R.string.element_call_a11y_microphone_no_device)
        onNodeWithTag(ElementCallTestTags.MINIMIZED_MICROPHONE)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf(noDevice)))
    }

    /** Lattice: a bar given no deafen draws none, as before; one given it deafens, and offers to undeafen while deafened. */
    @Test
    fun `deafen is drawn only where the host gives it`() = runAndroidComposeUiTest<ComponentActivity> {
        var deafenGiven by mutableStateOf(false)
        var call by mutableStateOf(aCallSnapshot())
        val deafens = mutableListOf<Boolean>()
        setContent {
            ElementCallMinimizedBar(
                call = call,
                onToggleMicrophone = {},
                onHangUp = {},
                onClick = {},
                onToggleDeafen = { deafens += !call.isDeafened }.takeIf { deafenGiven },
            )
        }
        onNodeWithTag(ElementCallTestTags.MINIMIZED_DEAFEN).assertDoesNotExist()

        deafenGiven = true
        clickOnContentDescription(R.string.element_call_a11y_deafen)
        call = aCallSnapshot(isMicrophoneMuted = true, isDeafened = true)
        clickOnContentDescription(R.string.element_call_a11y_undeafen)

        assertThat(deafens).containsExactly(true, false).inOrder()
        onNodeWithTag(ElementCallTestTags.MINIMIZED_DEAFEN)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Deafened"))
    }

    /** Lattice: the camera and the share where the host gives them, the share only on a call that can share; each calls back once. */
    @Test
    fun `the camera and the share are drawn where given and call back`() = runAndroidComposeUiTest<ComponentActivity> {
        var call by mutableStateOf(aCallSnapshot())
        val cameras = EnsureCalledOnce()
        val shares = EnsureCalledOnce()
        setContent {
            ElementCallMinimizedBar(
                call = call,
                onToggleMicrophone = {},
                onHangUp = {},
                onClick = {},
                onToggleCamera = cameras,
                onToggleScreenShare = shares,
            )
        }
        onNodeWithTag(ElementCallTestTags.MINIMIZED_SCREEN_SHARE).assertDoesNotExist()

        call = aCallSnapshot().copy(isScreenShareAvailable = true)
        clickOnContentDescription(R.string.element_call_a11y_turn_camera_on)
        clickOnContentDescription(R.string.element_call_a11y_start_screen_share)

        cameras.assertSuccess()
        shares.assertSuccess()
    }

    /** Lattice: a bar given neither draws neither, as before. */
    @Test
    fun `a bar given no camera and no share draws neither`() = runAndroidComposeUiTest<ComponentActivity> {
        setContent {
            ElementCallMinimizedBar(
                call = aCallSnapshot().copy(isScreenShareAvailable = true),
                onToggleMicrophone = {},
                onHangUp = {},
                onClick = {},
            )
        }

        onNodeWithTag(ElementCallTestTags.MINIMIZED_CAMERA).assertDoesNotExist()
        onNodeWithTag(ElementCallTestTags.MINIMIZED_SCREEN_SHARE).assertDoesNotExist()
    }

    /** Lattice: the labels are what a tap does: turn a camera off, stop a share, and say why a refused camera cannot start. */
    @Test
    fun `the camera and the share say what a tap does`() = runAndroidComposeUiTest<ComponentActivity> {
        var call by mutableStateOf(
            aCallSnapshot().copy(isScreenShareAvailable = true, isScreenSharing = true, isCameraPermissionGranted = true, isCameraEnabled = true),
        )
        val cameras = mutableListOf<Unit>()
        val shares = mutableListOf<Unit>()
        setContent {
            ElementCallMinimizedBar(
                call = call,
                onToggleMicrophone = {},
                onHangUp = {},
                onClick = {},
                onToggleCamera = { cameras += Unit },
                onToggleScreenShare = { shares += Unit },
            )
        }

        clickOnContentDescription(R.string.element_call_a11y_turn_camera_off)
        clickOnContentDescription(R.string.element_call_a11y_stop_screen_share)
        call = aCallSnapshot().copy(isCameraPermissionRefused = true)
        clickOnContentDescription(R.string.element_call_a11y_camera_blocked)

        assertThat(cameras).hasSize(2)
        assertThat(shares).hasSize(1)
    }
}
