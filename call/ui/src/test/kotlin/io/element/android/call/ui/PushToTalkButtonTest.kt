/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import com.google.common.truth.Truth.assertThat
import io.element.android.call.tests.testutils.robolectric.RobolectricTest
import org.junit.Rule
import org.junit.Test

/** Lattice: the hold-to-talk button holds from the finger down to the finger up, and never leaves anything held. */
class PushToTalkButtonTest : RobolectricTest() {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val held = mutableListOf<Boolean>()

    @Test
    fun `held while the finger is down, wherever it moves`() {
        rule.setContent {
            PushToTalkButton(
            look = PushToTalkButtonLook.READY,
            onHeldChange = { held += it },
            modifier = Modifier.width(PUSH_TO_TALK_MAX_WIDTH)
        )
        }

        rule.onNodeWithTag(ElementCallTestTags.PUSH_TO_TALK).performTouchInput { down(center) }
        rule.runOnIdle { assertThat(held).containsExactly(true) }

        // Slid off the button while talking: still talking.
        rule.onNodeWithTag(ElementCallTestTags.PUSH_TO_TALK).performTouchInput { moveBy(Offset(0f, -400f)) }
        rule.runOnIdle { assertThat(held).containsExactly(true) }

        rule.onNodeWithTag(ElementCallTestTags.PUSH_TO_TALK).performTouchInput { up() }
        rule.runOnIdle { assertThat(held).containsExactly(true, false).inOrder() }
    }

    @Test
    fun `a button gone while held lets go`() {
        var isShown by mutableStateOf(true)
        rule.setContent {
            if (isShown) PushToTalkButton(look = PushToTalkButtonLook.READY, onHeldChange = { held += it }, modifier = Modifier.width(PUSH_TO_TALK_MAX_WIDTH))
        }
        rule.onNodeWithTag(ElementCallTestTags.PUSH_TO_TALK).performTouchInput { down(center) }
        rule.runOnIdle { isShown = false }
        rule.runOnIdle { assertThat(held).containsExactly(true, false).inOrder() }
    }

    @Test
    fun `muted, a press still reaches the call, which sends nothing`() {
        rule.setContent {
            PushToTalkButton(
            look = PushToTalkButtonLook.MUTED,
            onHeldChange = { held += it },
            modifier = Modifier.width(PUSH_TO_TALK_MAX_WIDTH)
        )
        }
        rule.onNodeWithTag(ElementCallTestTags.PUSH_TO_TALK).performTouchInput {
            down(center)
            up()
        }
        rule.runOnIdle { assertThat(held).containsExactly(true, false).inOrder() }
    }
}
