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
                onToggleDeafened = if (deafenGiven) ({ deafens += !call.isDeafened }) else null,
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
}
