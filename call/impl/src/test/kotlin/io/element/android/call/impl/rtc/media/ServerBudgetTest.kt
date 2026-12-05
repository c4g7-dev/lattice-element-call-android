/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.rtc.media

import com.google.common.truth.Truth.assertThat
import io.element.android.call.api.rtc.MatrixRtcServerBudget
import io.element.android.call.api.rtc.MatrixRtcVideoCodec
import org.junit.Test

class ServerBudgetTest {
    @Test
    fun `only a number from 0,001 to 100 000 is a budget`() {
        listOf(0.001, 0.5, 20.0, 100_000.0).forEach { assertThat(ServerBudget.validMbps(it)).isEqualTo(it) }
        listOf(
            null,
            0.0,
            -0.0,
            -20.0,
            0.000_9,
            100_000.000_1,
            1e9,
            Double.NaN,
            Double.POSITIVE_INFINITY,
            Double.NEGATIVE_INFINITY,
        ).forEach { assertThat(ServerBudget.validMbps(it)).isNull() }
    }

    @Test
    fun `the floor is 1,5 Mbit per second at 1080p, in proportion to the pixels`() {
        assertThat(ServerBudget.floor(1920L * 1080)).isEqualTo(1_500_000)
        assertThat(ServerBudget.floor(1280L * 720)).isEqualTo(666_667)
        assertThat(ServerBudget.floor(2560L * 1440)).isEqualTo(2_666_667)
        // A size that is not known is taken for 1080p.
        assertThat(ServerBudget.floor(0)).isEqualTo(1_500_000)
        assertThat(ServerBudget.floor(-1)).isEqualTo(1_500_000)
    }

    @Test
    fun `the budget is shared by the viewers`() {
        // The desktop's example: 20 Mbit/s and eight watching, 2.5 each.
        assertThat(ServerBudget.bitrate(chosen = 8_000_000, pixels = PIXELS_1080P, viewers = 8, budgetMbps = 20.0)).isEqualTo(2_500_000)
        assertThat(ServerBudget.bitrate(chosen = 8_000_000, pixels = PIXELS_1080P, viewers = 3, budgetMbps = 20.0)).isEqualTo(6_666_667)
        // Nobody watching is one viewer: the budget is not divided by zero.
        assertThat(ServerBudget.bitrate(chosen = 8_000_000, pixels = PIXELS_1080P, viewers = 0, budgetMbps = 5.0)).isEqualTo(5_000_000)
        assertThat(ServerBudget.bitrate(chosen = 8_000_000, pixels = PIXELS_1080P, viewers = 1, budgetMbps = 5.0)).isEqualTo(5_000_000)
    }

    @Test
    fun `the budget never takes a picture below its floor`() {
        assertThat(ServerBudget.bitrate(chosen = 8_000_000, pixels = PIXELS_1080P, viewers = 100, budgetMbps = 20.0)).isEqualTo(1_500_000)
        assertThat(ServerBudget.bitrate(chosen = 3_000_000, pixels = 1280L * 720, viewers = 100, budgetMbps = 20.0)).isEqualTo(666_667)
        assertThat(ServerBudget.bitrate(chosen = 10_000_000, pixels = 2560L * 1440, viewers = 1_000, budgetMbps = 0.001)).isEqualTo(2_666_667)
    }

    @Test
    fun `the budget never raises a bitrate, not even to its floor`() {
        // Under the floor already: it stays where it was.
        assertThat(ServerBudget.bitrate(chosen = 1_000_000, pixels = PIXELS_1080P, viewers = 100, budgetMbps = 20.0)).isEqualTo(1_000_000)
        // A budget larger than the bitrate: unchanged.
        assertThat(ServerBudget.bitrate(chosen = 3_000_000, pixels = 1280L * 720, viewers = 2, budgetMbps = 100_000.0)).isEqualTo(3_000_000)
        // Every combination of a grid, whatever it is.
        val chosens = listOf(1L, 100_000L, 666_667L, 1_500_000L, 2_500_000L, 3_000_000L, 10_000_000L)
        val sizes = listOf(0L, 320L * 180, 1280L * 720, PIXELS_1080P, 2560L * 1440, 3840L * 2160)
        val budgets = listOf(0.001, 0.5, 2.5, 20.0, 300.0, 100_000.0)
        for (chosen in chosens) {
            for (pixels in sizes) {
                for (viewers in 0..12) {
                    for (budget in budgets) {
                        assertThat(ServerBudget.bitrate(chosen, pixels, viewers, budget)).isAtMost(chosen)
                    }
                }
            }
        }
    }

    @Test
    fun `a limit is told only where the budget lowers the bitrate`() {
        val eightViewers = MatrixRtcServerBudget(mbps = 20.0, viewers = 8)
        assertThat(ServerBudget.limit(chosen = 8_000_000, width = 1920, height = 1080, budget = eightViewers)).isEqualTo(2_500_000)
        assertThat(ServerBudget.limit(chosen = 2_000_000, width = 1920, height = 1080, budget = eightViewers)).isNull()
        assertThat(ServerBudget.limit(chosen = 2_500_000, width = 1920, height = 1080, budget = eightViewers)).isNull()
        // No budget, or one that is not a budget: nothing changes.
        assertThat(ServerBudget.limit(chosen = 8_000_000, width = 1920, height = 1080, budget = null)).isNull()
        assertThat(ServerBudget.limit(chosen = 8_000_000, width = 1920, height = 1080, budget = MatrixRtcServerBudget(0.0, 8))).isNull()
        assertThat(ServerBudget.limit(chosen = 8_000_000, width = 1920, height = 1080, budget = MatrixRtcServerBudget(-5.0, 8))).isNull()
        assertThat(ServerBudget.limit(chosen = 8_000_000, width = 1920, height = 1080, budget = MatrixRtcServerBudget(Double.NaN, 8))).isNull()
        assertThat(ServerBudget.limit(chosen = 8_000_000, width = 1920, height = 1080, budget = MatrixRtcServerBudget(1e6, 8))).isNull()
    }

    @Test
    fun `a camera is held at its top layer's floor for 720p`() {
        val chosen = CameraDefaultBitrate.of(1280, 720, MatrixRtcVideoCodec.AUTO)
        val crowded = MatrixRtcServerBudget(mbps = 20.0, viewers = 40)
        assertThat(ServerBudget.limit(chosen = chosen, width = 1280, height = 720, budget = crowded)).isEqualTo(666_667)
    }

    @Test
    fun `a camera's bitrate without a budget is LiveKit's`() {
        // The first preset wider than the picture: 1080p's for a 1280 by 720 camera.
        assertThat(CameraDefaultBitrate.of(1280, 720, MatrixRtcVideoCodec.AUTO)).isEqualTo(3_000_000)
        assertThat(CameraDefaultBitrate.of(1280, 720, MatrixRtcVideoCodec.VP8)).isEqualTo(3_000_000)
        assertThat(CameraDefaultBitrate.of(1280, 720, MatrixRtcVideoCodec.H264)).isEqualTo(3_000_000)
        assertThat(CameraDefaultBitrate.of(1280, 720, MatrixRtcVideoCodec.VP9)).isEqualTo(2_550_000)
        assertThat(CameraDefaultBitrate.of(1280, 720, MatrixRtcVideoCodec.AV1)).isEqualTo(2_100_000)
        // Upright is the same picture.
        assertThat(CameraDefaultBitrate.of(720, 1280, MatrixRtcVideoCodec.VP8)).isEqualTo(3_000_000)
        // 4:3 has presets of its own.
        assertThat(CameraDefaultBitrate.of(960, 720, MatrixRtcVideoCodec.VP8)).isEqualTo(2_500_000)
        assertThat(CameraDefaultBitrate.of(640, 480, MatrixRtcVideoCodec.VP8)).isEqualTo(450_000)
        // Wider than every preset: the widest.
        assertThat(CameraDefaultBitrate.of(3840, 2160, MatrixRtcVideoCodec.VP8)).isEqualTo(8_000_000)
    }

    private companion object {
        const val PIXELS_1080P = 1920L * 1080
    }
}
