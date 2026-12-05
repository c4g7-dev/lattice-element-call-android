/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.connection

import com.google.common.truth.Truth.assertThat
import io.element.android.call.api.rtc.MatrixRtcServerBudget
import io.element.android.call.test.FakeMatrixRtcMediaSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class CallServerBudgetTest {
    @Test
    fun `what the host reads is a budget only when it is one`() = runTest {
        assertThat(CallServerBudget.readValid { 20.0 }).isEqualTo(20.0)
        assertThat(CallServerBudget.readValid { 0.001 }).isEqualTo(0.001)
        assertThat(CallServerBudget.readValid { null }).isNull()
        assertThat(CallServerBudget.readValid { 0.0 }).isNull()
        assertThat(CallServerBudget.readValid { -3.0 }).isNull()
        assertThat(CallServerBudget.readValid { 1e12 }).isNull()
        assertThat(CallServerBudget.readValid { Double.NaN }).isNull()
        // A failure, or no answer in time, is no budget, and no failure of the call.
        assertThat(CallServerBudget.readValid { error("No well-known") }).isNull()
        assertThat(CallServerBudget.readValid { awaitCancellation() }).isNull()
    }

    @Test
    fun `everybody but us watches`() {
        assertThat(CallServerBudget.viewersOf(0)).isEqualTo(0)
        assertThat(CallServerBudget.viewersOf(1)).isEqualTo(0)
        assertThat(CallServerBudget.viewersOf(2)).isEqualTo(1)
        assertThat(CallServerBudget.viewersOf(9)).isEqualTo(8)
    }

    @Test
    fun `the budget follows the viewers as they come and go`() = runTest {
        val session = FakeMatrixRtcMediaSession()
        val memberCount = MutableStateFlow(1)
        val budget = CallServerBudget(CompletableDeferred(20.0))
        val following = backgroundScope.launch { budget.follow(memberCount, session) }
        runCurrent()
        memberCount.value = 4
        runCurrent()
        // The same viewers again tell nothing new.
        memberCount.value = 4
        runCurrent()
        memberCount.value = 9
        runCurrent()
        following.cancel()
        assertThat(session.serverBudgets).containsExactly(
            MatrixRtcServerBudget(mbps = 20.0, viewers = 0),
            MatrixRtcServerBudget(mbps = 20.0, viewers = 3),
            MatrixRtcServerBudget(mbps = 20.0, viewers = 8),
        ).inOrder()
    }

    @Test
    fun `without a budget nothing is followed`() = runTest {
        val session = FakeMatrixRtcMediaSession()
        val budget = CallServerBudget(CompletableDeferred<Double?>(null))
        backgroundScope.launch { budget.follow(MutableStateFlow(5), session) }
        runCurrent()
        assertThat(session.serverBudgets).isEmpty()
    }

    @Test
    fun `waiting for the budget is brief`() = runTest {
        val slow = CallServerBudget.read(backgroundScope) {
            delay(5.seconds)
            20.0
        }
        assertThat(slow.await(2.seconds)).isNull()
        advanceTimeBy(3.seconds + 1.milliseconds)
        assertThat(slow.await(2.seconds)).isEqualTo(20.0)
    }
}
