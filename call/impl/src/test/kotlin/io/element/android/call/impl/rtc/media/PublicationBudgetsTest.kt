/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.rtc.media

import com.google.common.truth.Truth.assertThat
import io.element.android.call.api.rtc.MatrixRtcCameraResolution
import io.element.android.call.api.rtc.MatrixRtcServerBudget
import io.element.android.call.api.rtc.MatrixRtcStreamKind
import io.element.android.call.api.rtc.MatrixRtcVideoCodec
import org.junit.Test

class PublicationBudgetsTest {
    @Test
    fun `without a budget the camera is left to the core and the share keeps its own bitrate and rate`() {
        val budgets = PublicationBudgets()
        assertThat(budgets.cameraEncoding(1280, 720, MatrixRtcVideoCodec.AUTO)).isNull()
        val share = budgets.screenEncoding(1920, 1080, chosen = 6_635_520, framesPerSecond = 30)
        assertThat(share.maxBitrateBps).isEqualTo(6_635_520uL)
        assertThat(share.maxFramerate).isEqualTo(30u)
        assertThat(budgets.limitOf(MatrixRtcStreamKind.CAMERA)).isNull()
        assertThat(budgets.limitOf(MatrixRtcStreamKind.SCREEN_SHARE)).isNull()
    }

    @Test
    fun `a budget holds the share and the camera's top layer, and leaves their frame rates alone`() {
        val budgets = PublicationBudgets().apply { budget = MatrixRtcServerBudget(mbps = 20.0, viewers = 8) }
        val share = budgets.screenEncoding(1920, 1080, chosen = 6_635_520, framesPerSecond = 15)
        assertThat(share.maxBitrateBps).isEqualTo(2_500_000uL)
        assertThat(share.maxFramerate).isEqualTo(15u)
        // LiveKit's 3 Mbit/s for a 720p camera, held to 2.5.
        val camera = budgets.cameraEncoding(1280, 720, MatrixRtcVideoCodec.VP8)!!
        assertThat(camera.maxBitrateBps).isEqualTo(2_500_000uL)
        // The core fills in LiveKit's own.
        assertThat(camera.maxFramerate).isNull()
        assertThat(budgets.limitOf(MatrixRtcStreamKind.SCREEN_SHARE)).isEqualTo(2_500_000)
        assertThat(budgets.limitOf(MatrixRtcStreamKind.CAMERA)).isEqualTo(2_500_000)
    }

    @Test
    fun `Lattice - a 1080p camera is sent at up to 6 Mbit, held to the budget like any other`() {
        val budgets = PublicationBudgets()
        assertThat(budgets.cameraEncoding(1920, 1080, MatrixRtcVideoCodec.VP8, MatrixRtcCameraResolution.FULL_HD_1080P)?.maxBitrateBps)
            .isEqualTo(6_000_000uL)
        assertThat(budgets.limitOf(MatrixRtcStreamKind.CAMERA)).isNull()
        // A camera that could not reach 1080 is sent as LiveKit sends its size.
        assertThat(budgets.cameraEncoding(1280, 720, MatrixRtcVideoCodec.VP8, MatrixRtcCameraResolution.FULL_HD_1080P)).isNull()

        budgets.budget = MatrixRtcServerBudget(mbps = 20.0, viewers = 8)
        assertThat(budgets.cameraEncoding(1920, 1080, MatrixRtcVideoCodec.VP8, MatrixRtcCameraResolution.FULL_HD_1080P)?.maxBitrateBps)
            .isEqualTo(2_500_000uL)
        assertThat(budgets.limitOf(MatrixRtcStreamKind.CAMERA)).isEqualTo(2_500_000)
    }

    @Test
    fun `Lattice - the share sheet is told what a share would be held to, and nothing is kept for the card`() {
        val budgets = PublicationBudgets()
        assertThat(budgets.screenLimit(1920, 1080, 6_635_520)).isNull()
        budgets.budget = MatrixRtcServerBudget(mbps = 20.0, viewers = 8)
        assertThat(budgets.screenLimit(1920, 1080, 6_635_520)).isEqualTo(2_500_000)
        assertThat(budgets.limitOf(MatrixRtcStreamKind.SCREEN_SHARE)).isNull()
        // Not lowered: no line.
        budgets.budget = MatrixRtcServerBudget(mbps = 300.0, viewers = 2)
        assertThat(budgets.screenLimit(1920, 1080, 6_635_520)).isNull()
    }

    @Test
    fun `a budget never raises what would be sent, and then has no line`() {
        val budgets = PublicationBudgets().apply { budget = MatrixRtcServerBudget(mbps = 300.0, viewers = 2) }
        assertThat(budgets.cameraEncoding(1280, 720, MatrixRtcVideoCodec.AV1)).isNull()
        val share = budgets.screenEncoding(1080, 2400, chosen = 8_294_400, framesPerSecond = 30)
        assertThat(share.maxBitrateBps).isEqualTo(8_294_400uL)
        assertThat(budgets.limitOf(MatrixRtcStreamKind.CAMERA)).isNull()
        assertThat(budgets.limitOf(MatrixRtcStreamKind.SCREEN_SHARE)).isNull()
        // Nor a share already under the floor of its size.
        budgets.budget = MatrixRtcServerBudget(mbps = 1.0, viewers = 40)
        assertThat(budgets.screenEncoding(1920, 1080, chosen = 1_200_000, framesPerSecond = 15).maxBitrateBps).isEqualTo(1_200_000uL)
        assertThat(budgets.limitOf(MatrixRtcStreamKind.SCREEN_SHARE)).isNull()
    }

    @Test
    fun `each publication is held with the viewers of its moment, and forgotten with it`() {
        val budgets = PublicationBudgets().apply { budget = MatrixRtcServerBudget(mbps = 20.0, viewers = 2) }
        assertThat(budgets.screenEncoding(1920, 1080, 10_000_000, 30).maxBitrateBps).isEqualTo(10_000_000uL)
        budgets.forget(MatrixRtcStreamKind.SCREEN_SHARE)
        budgets.budget = MatrixRtcServerBudget(mbps = 20.0, viewers = 10)
        assertThat(budgets.screenEncoding(1920, 1080, 10_000_000, 30).maxBitrateBps).isEqualTo(2_000_000uL)
        assertThat(budgets.limitOf(MatrixRtcStreamKind.SCREEN_SHARE)).isEqualTo(2_000_000)
        budgets.forget(MatrixRtcStreamKind.SCREEN_SHARE)
        assertThat(budgets.limitOf(MatrixRtcStreamKind.SCREEN_SHARE)).isNull()
    }
}
