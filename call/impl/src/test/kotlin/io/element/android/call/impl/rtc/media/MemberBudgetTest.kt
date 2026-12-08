/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.rtc.media

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.ceil

/**
 * Lattice: the desktop's `serverMemberBudget`, element-call `src/state/egressBudget.test.ts`, case by case with its numbers:
 * a member sends the same from either.
 */
class MemberBudgetTest {
    private val camera = BudgetedTrack(chosen = 6_000_000, pixels = PIXELS_1080P)

    private fun alone(viewers: Int, budgetMbps: Double) = serverMemberBudget(viewers = viewers, budgetMbps = budgetMbps, camera = camera).camera

    @Test
    fun `one track - the budget is divided between the viewers`() {
        // Five in the call: four receive it, 20 Mbit/s each.
        assertThat(alone(viewers = 4, budgetMbps = 80.0)).isEqualTo(6_000_000)
        assertThat(alone(viewers = 4, budgetMbps = 16.0)).isEqualTo(4_000_000)
        assertThat(alone(viewers = 3, budgetMbps = 10.0)).isEqualTo(3_333_333)
    }

    @Test
    fun `one track - nobody watching counts as one viewer`() {
        assertThat(alone(viewers = 0, budgetMbps = 4.0)).isEqualTo(4_000_000)
    }

    @Test
    fun `one track - what was chosen is never raised, not even to the floor`() {
        val low = BudgetedTrack(chosen = 1_000_000, pixels = PIXELS_1080P)
        assertThat(serverMemberBudget(viewers = 1, budgetMbps = 1_000.0, camera = low).camera).isEqualTo(1_000_000)
        assertThat(serverMemberBudget(viewers = 100, budgetMbps = 1.0, camera = low).camera).isEqualTo(1_000_000)
    }

    @Test
    fun `one track - it stops at the floor`() {
        assertThat(alone(viewers = 50, budgetMbps = 10.0)).isEqualTo(1_500_000)
        val camera720 = camera.copy(pixels = 1280L * 720)
        assertThat(serverMemberBudget(viewers = 50, budgetMbps = 10.0, camera = camera720).camera).isEqualTo(666_667)
    }

    @Test
    fun `one track - nothing for a track that is not there`() {
        assertThat(serverMemberBudget(viewers = 4, budgetMbps = 16.0)).isEqualTo(MemberBudget())
        assertThat(serverMemberBudget(viewers = 4, budgetMbps = 16.0, camera = camera)).isEqualTo(MemberBudget(camera = 4_000_000))
    }

    private val share1440 = BudgetedTrack(chosen = 12_000_000, pixels = 2560L * 1440)

    @Test
    fun `camera and share - both left alone when the budget holds them`() {
        // 100 Mbit/s for 4 viewers: 25 each, and 18 are asked for.
        assertThat(serverMemberBudget(viewers = 4, budgetMbps = 100.0, share = share1440, camera = camera))
            .isEqualTo(MemberBudget(share = 12_000_000, camera = 6_000_000))
    }

    @Test
    fun `camera and share - a viewer's part divided in proportion to what each asks for`() {
        // 36 Mbit/s for 4 viewers: 9 each, two thirds to the share.
        assertThat(serverMemberBudget(viewers = 4, budgetMbps = 36.0, share = share1440, camera = camera))
            .isEqualTo(MemberBudget(share = 6_000_000, camera = 3_000_000))
    }

    @Test
    fun `camera and share - never more together than a viewer's part, above their floors`() {
        for (viewers in listOf(1, 2, 3, 5, 8)) {
            val budget = serverMemberBudget(viewers = viewers, budgetMbps = 40.0, share = share1440, camera = camera)
            val sum = (budget.share ?: 0) + (budget.camera ?: 0)
            assertThat(sum.toDouble()).isAtMost(ceil(40_000_000.0 / viewers * 1.000001))
        }
    }

    @Test
    fun `camera and share - a track kept at its floor, the other getting what is left`() {
        // 4.2 Mbit/s a viewer: in proportion the camera would get 1.4, below its 1.5 floor.
        assertThat(serverMemberBudget(viewers = 1, budgetMbps = 4.2, share = share1440, camera = camera))
            .isEqualTo(MemberBudget(share = 2_700_000, camera = 1_500_000))
        // A big camera beside a small share: the share would get 1.07 of 3.2, below its 1.5 floor.
        assertThat(
            serverMemberBudget(
                viewers = 1,
                budgetMbps = 3.2,
                share = BudgetedTrack(chosen = 1_600_000, pixels = PIXELS_1080P),
                camera = BudgetedTrack(chosen = 3_200_000, pixels = PIXELS_1080P),
            )
        ).isEqualTo(MemberBudget(share = 1_500_000, camera = 1_700_000))
    }

    @Test
    fun `camera and share - both at their floors when there is not enough for them`() {
        assertThat(serverMemberBudget(viewers = 50, budgetMbps = 10.0, share = share1440, camera = camera))
            .isEqualTo(MemberBudget(share = 2_666_667, camera = 1_500_000))
    }

    @Test
    fun `camera and share - the share's sound is taken off first`() {
        // 9.192 Mbit/s a viewer, less 0.192 for the audio: 9 to divide.
        assertThat(serverMemberBudget(viewers = 4, budgetMbps = 36.768, share = share1440, camera = camera, audio = 192_000))
            .isEqualTo(MemberBudget(share = 6_000_000, camera = 3_000_000))
        // The audio alone takes nothing from a share the budget holds.
        assertThat(serverMemberBudget(viewers = 1, budgetMbps = 100.0, share = share1440, audio = 192_000))
            .isEqualTo(MemberBudget(share = 12_000_000))
    }

    private val share1080 = BudgetedTrack(chosen = 6_000_000, pixels = PIXELS_1080P)
    private val camera720 = BudgetedTrack(chosen = 1_000_000, pixels = 1280L * 720)

    @Test
    fun `several shares - the camera one more track, each above its floor`() {
        // 8 Mbit/s a viewer: in proportion the camera would get 0.62, below its 0.67 floor.
        assertThat(serverMemberBudget(viewers = 1, budgetMbps = 8.0, share = share1080, otherShares = listOf(share1080), camera = camera720))
            .isEqualTo(MemberBudget(share = 3_666_667, otherShares = listOf(3_666_667), camera = 666_667))
    }

    @Test
    fun `several shares - left alone when the budget holds them all`() {
        assertThat(
            serverMemberBudget(viewers = 2, budgetMbps = 100.0, share = share1080, otherShares = listOf(share1080, share1080), camera = camera720)
        ).isEqualTo(MemberBudget(share = 6_000_000, otherShares = listOf(6_000_000, 6_000_000), camera = 1_000_000))
    }

    @Test
    fun `several shares - every share's sound taken off first`() {
        assertThat(serverMemberBudget(viewers = 1, budgetMbps = 6.384, share = share1080, otherShares = listOf(share1080), audio = 2 * 192_000L))
            .isEqualTo(MemberBudget(share = 3_000_000, otherShares = listOf(3_000_000)))
    }

    @Test
    fun `several shares - with one share it is what it always was`() {
        val one = serverMemberBudget(viewers = 3, budgetMbps = 12.0, share = share1080, camera = camera720)
        assertThat(serverMemberBudget(viewers = 3, budgetMbps = 12.0, share = share1080, otherShares = emptyList(), camera = camera720)).isEqualTo(one)
        assertThat(one.otherShares).isEmpty()
    }

    @Test
    fun `no track is ever sent above what it chose, at any budget and any number of viewers`() {
        val chosens = listOf(1L, 100_000L, 666_667L, 1_500_000L, 3_000_000L, 10_000_000L)
        val sizes = listOf(0L, 1280L * 720, PIXELS_1080P, 2560L * 1440)
        for (shareChosen in chosens) {
            for (cameraChosen in chosens) {
                for (pixels in sizes) {
                    for (viewers in 0..12) {
                        for (mbps in listOf(0.001, 2.5, 20.0, 100_000.0)) {
                            val budget = serverMemberBudget(
                                viewers = viewers,
                                budgetMbps = mbps,
                                share = BudgetedTrack(shareChosen, pixels),
                                camera = BudgetedTrack(cameraChosen, pixels),
                                audio = 160_000,
                            )
                            assertThat(budget.share).isAtMost(shareChosen)
                            assertThat(budget.camera).isAtMost(cameraChosen)
                        }
                    }
                }
            }
        }
    }

    private companion object {
        const val PIXELS_1080P = 1920L * 1080
    }
}
