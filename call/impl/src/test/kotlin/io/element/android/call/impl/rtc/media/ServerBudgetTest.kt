/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.rtc.media

import com.google.common.truth.Truth.assertThat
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
    fun `a camera is held at its top layer's floor for 720p`() {
        val chosen = CameraDefaultBitrate.of(1280, 720, MatrixRtcVideoCodec.AUTO)
        val crowded = serverMemberBudget(viewers = 40, budgetMbps = 20.0, camera = BudgetedTrack(chosen, 1280L * 720))
        assertThat(crowded.camera).isEqualTo(666_667)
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
}
