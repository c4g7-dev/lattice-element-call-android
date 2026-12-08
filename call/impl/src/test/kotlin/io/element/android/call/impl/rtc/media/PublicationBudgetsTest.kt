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
import io.element.android.call.api.rtc.MatrixRtcStreamKind.CAMERA
import io.element.android.call.api.rtc.MatrixRtcStreamKind.SCREEN_SHARE
import io.element.android.call.api.rtc.MatrixRtcVideoCodec
import org.junit.Test
import org.matrix.rtc.FfiVideoEncodingLimits

class PublicationBudgetsTest {
    private val both = setOf(CAMERA, SCREEN_SHARE)

    /** Applies what [PublicationBudgets.wanted] says, as the session does, and gives it back as bit/s. */
    private fun PublicationBudgets.reapply(published: Set<MatrixRtcStreamKind> = both): Map<MatrixRtcStreamKind, Long> =
        wanted(published).onEach { (kind, encoding) -> applied(kind, encoding) }.mapValues { it.value.maxBitrateBps!!.toLong() }

    @Test
    fun `without a budget the camera is left to the core and the share keeps its own bitrate and rate`() {
        val budgets = PublicationBudgets()
        assertThat(budgets.cameraEncoding(1280, 720, MatrixRtcVideoCodec.AUTO)).isNull()
        val share = budgets.screenEncoding(1920, 1080, chosen = 6_635_520, framesPerSecond = 30)
        assertThat(share.maxBitrateBps).isEqualTo(6_635_520uL)
        assertThat(share.maxFramerate).isEqualTo(30u)
        assertThat(budgets.limitOf(CAMERA)).isNull()
        assertThat(budgets.limitOf(SCREEN_SHARE)).isNull()
        assertThat(budgets.wanted(both)).isEmpty()
    }

    @Test
    fun `the camera alone is held as the desktop holds it, its frame rate LiveKit's`() {
        val budgets = PublicationBudgets().apply { budget = MatrixRtcServerBudget(mbps = 20.0, viewers = 8) }
        // LiveKit's 3 Mbit/s for a 720p camera, held to 20 / 8.
        val camera = budgets.cameraEncoding(1280, 720, MatrixRtcVideoCodec.VP8)!!
        assertThat(camera.maxBitrateBps).isEqualTo(2_500_000uL)
        assertThat(camera.maxFramerate).isNull()
        assertThat(budgets.limitOf(CAMERA)).isEqualTo(2_500_000)
    }

    @Test
    fun `Lattice - a 1080p camera is sent at up to 6 Mbit, held to the budget like any other`() {
        val budgets = PublicationBudgets()
        assertThat(budgets.cameraEncoding(1920, 1080, MatrixRtcVideoCodec.VP8, MatrixRtcCameraResolution.FULL_HD_1080P)?.maxBitrateBps)
            .isEqualTo(6_000_000uL)
        assertThat(budgets.limitOf(CAMERA)).isNull()
        // A camera that could not reach 1080 is sent as LiveKit sends its size.
        assertThat(budgets.cameraEncoding(1280, 720, MatrixRtcVideoCodec.VP8, MatrixRtcCameraResolution.FULL_HD_1080P)).isNull()

        budgets.budget = MatrixRtcServerBudget(mbps = 20.0, viewers = 8)
        assertThat(budgets.cameraEncoding(1920, 1080, MatrixRtcVideoCodec.VP8, MatrixRtcCameraResolution.FULL_HD_1080P)?.maxBitrateBps)
            .isEqualTo(2_500_000uL)
        assertThat(budgets.limitOf(CAMERA)).isEqualTo(2_500_000)
    }

    @Test
    fun `the camera and the share divide one viewer's part, as the desktop for the same numbers`() {
        // The desktop's case: a 1440p share at 12 Mbit/s beside a 1080p camera at 6, 36 Mbit/s for 4 viewers.
        val budgets = PublicationBudgets().apply { budget = MatrixRtcServerBudget(mbps = 36.0, viewers = 4) }
        assertThat(budgets.cameraEncoding(1920, 1080, MatrixRtcVideoCodec.VP8, MatrixRtcCameraResolution.FULL_HD_1080P)?.maxBitrateBps)
            .isEqualTo(6_000_000uL)
        assertThat(budgets.screenEncoding(2560, 1440, chosen = 12_000_000, framesPerSecond = 30).maxBitrateBps).isEqualTo(6_000_000uL)
        // The camera gives up its part to the share that started beside it.
        assertThat(budgets.reapply()).containsExactly(CAMERA, 3_000_000L)
        assertThat(budgets.limitOf(CAMERA)).isEqualTo(3_000_000)
        assertThat(budgets.limitOf(SCREEN_SHARE)).isEqualTo(6_000_000)
        // Told once: nothing more to change.
        assertThat(budgets.wanted(both)).isEmpty()
    }

    @Test
    fun `the share's sound is taken off first`() {
        val budgets = PublicationBudgets().apply { budget = MatrixRtcServerBudget(mbps = 36.768, viewers = 4) }
        budgets.cameraEncoding(1920, 1080, MatrixRtcVideoCodec.VP8, MatrixRtcCameraResolution.FULL_HD_1080P)
        budgets.screenEncoding(2560, 1440, chosen = 12_000_000, framesPerSecond = 30)
        budgets.setShareAudio(192_000)
        assertThat(budgets.reapply()).containsExactly(CAMERA, 3_000_000L, SCREEN_SHARE, 6_000_000L)
        // The sound stops: 0.048 Mbit/s more each, in the same proportion.
        budgets.setShareAudio(0)
        assertThat(budgets.reapply()).containsExactly(CAMERA, 3_064_000L, SCREEN_SHARE, 6_128_000L)
    }

    @Test
    fun `the budget is applied again as people come and go`() {
        val budgets = PublicationBudgets().apply { budget = MatrixRtcServerBudget(mbps = 20.0, viewers = 2) }
        assertThat(budgets.screenEncoding(1920, 1080, 10_000_000, 30).maxBitrateBps).isEqualTo(10_000_000uL)
        assertThat(budgets.limitOf(SCREEN_SHARE)).isNull()
        budgets.budget = MatrixRtcServerBudget(mbps = 20.0, viewers = 10)
        assertThat(budgets.wanted(both)).containsExactly(SCREEN_SHARE, FfiVideoEncodingLimits(maxBitrateBps = 2_000_000uL, maxFramerate = 30u))
        assertThat(budgets.reapply()).containsExactly(SCREEN_SHARE, 2_000_000L)
        assertThat(budgets.limitOf(SCREEN_SHARE)).isEqualTo(2_000_000)
        // Back to what was chosen as they leave: the budget no longer lowers it.
        budgets.budget = MatrixRtcServerBudget(mbps = 20.0, viewers = 1)
        assertThat(budgets.reapply()).containsExactly(SCREEN_SHARE, 10_000_000L)
        assertThat(budgets.limitOf(SCREEN_SHARE)).isNull()
        // The share's gone: nothing to apply, nothing held.
        budgets.forget(SCREEN_SHARE)
        budgets.budget = MatrixRtcServerBudget(mbps = 20.0, viewers = 10)
        assertThat(budgets.wanted(both)).isEmpty()
        assertThat(budgets.limitOf(SCREEN_SHARE)).isNull()
    }

    @Test
    fun `the share is held with the people who see it, the camera with everybody`() {
        // Nine others in the call, 20 Mbit/s: a 1080p camera at 6 and a 1080p share at 6.
        val budgets = PublicationBudgets().apply { budget = MatrixRtcServerBudget(mbps = 20.0, viewers = 9) }
        budgets.cameraEncoding(1920, 1080, MatrixRtcVideoCodec.VP8, MatrixRtcCameraResolution.FULL_HD_1080P)
        budgets.screenEncoding(1920, 1080, chosen = 6_000_000, framesPerSecond = 30)
        // Before anybody says, everybody counts: 2.22 Mbit/s each, both at their 1.5 floor.
        budgets.reapply()
        assertThat(budgets.limitOf(SCREEN_SHARE)).isEqualTo(1_500_000)
        assertThat(budgets.limitOf(CAMERA)).isEqualTo(1_500_000)
        // Two watch: the share has 10 Mbit/s a viewer, of which its half is 5; the camera's stays at its floor.
        budgets.budget = MatrixRtcServerBudget(mbps = 20.0, viewers = 9, shareViewers = 2)
        assertThat(budgets.reapply()).containsExactly(SCREEN_SHARE, 5_000_000L)
        // Nobody watches: one viewer, 20 Mbit/s, all of it.
        budgets.budget = MatrixRtcServerBudget(mbps = 20.0, viewers = 9, shareViewers = 0)
        assertThat(budgets.reapply()).containsExactly(SCREEN_SHARE, 6_000_000L)
        assertThat(budgets.limitOf(SCREEN_SHARE)).isNull()
    }

    @Test
    fun `everybody watching is the desktop's number exactly`() {
        val desktop = serverMemberBudget(
            viewers = 4,
            budgetMbps = 16.0,
            share = BudgetedTrack(8_294_400, 1920L * 1080),
            camera = BudgetedTrack(3_000_000, 1280L * 720),
            audio = 160_000,
        )
        val budgets = PublicationBudgets().apply { budget = MatrixRtcServerBudget(mbps = 16.0, viewers = 4, shareViewers = 4) }
        budgets.cameraEncoding(1280, 720, MatrixRtcVideoCodec.VP8)
        budgets.screenEncoding(1920, 1080, chosen = 8_294_400, framesPerSecond = 30)
        budgets.setShareAudio(160_000)
        budgets.reapply()
        assertThat(budgets.limitOf(SCREEN_SHARE)).isEqualTo(desktop.share)
        assertThat(budgets.limitOf(CAMERA)).isEqualTo(desktop.camera)
    }

    @Test
    fun `a camera turned off gives its part back, and takes it again when it is on`() {
        val budgets = PublicationBudgets().apply { budget = MatrixRtcServerBudget(mbps = 36.0, viewers = 4) }
        budgets.cameraEncoding(1920, 1080, MatrixRtcVideoCodec.VP8, MatrixRtcCameraResolution.FULL_HD_1080P)
        budgets.screenEncoding(2560, 1440, chosen = 12_000_000, framesPerSecond = 30)
        budgets.reapply()
        budgets.setCameraSending(false)
        // The muted camera is left as it is; the share has the whole 9.
        assertThat(budgets.reapply()).containsExactly(SCREEN_SHARE, 9_000_000L)
        budgets.setCameraSending(true)
        assertThat(budgets.reapply()).containsExactly(SCREEN_SHARE, 6_000_000L)
    }

    @Test
    fun `a running share changed while it runs is encoded anew, frame rate and all`() {
        val budgets = PublicationBudgets().apply { budget = MatrixRtcServerBudget(mbps = 100.0, viewers = 2) }
        budgets.screenEncoding(1920, 1080, chosen = 6_635_520, framesPerSecond = 30)
        budgets.changeShare(2560, 1440, chosen = 10_000_000, framesPerSecond = 60)
        assertThat(budgets.wanted(both)).containsExactly(SCREEN_SHARE, FfiVideoEncodingLimits(maxBitrateBps = 10_000_000uL, maxFramerate = 60u))
        // Only a share that runs can be changed.
        budgets.forget(SCREEN_SHARE)
        budgets.changeShare(1920, 1080, chosen = 6_635_520, framesPerSecond = 30)
        assertThat(budgets.wanted(both)).isEmpty()
    }

    @Test
    fun `only what is published is changed, and a failed change is tried again`() {
        val budgets = PublicationBudgets().apply { budget = MatrixRtcServerBudget(mbps = 20.0, viewers = 2) }
        budgets.screenEncoding(1920, 1080, chosen = 10_000_000, framesPerSecond = 30)
        budgets.budget = MatrixRtcServerBudget(mbps = 20.0, viewers = 10)
        assertThat(budgets.wanted(setOf(CAMERA))).isEmpty()
        // Not told it was applied: still wanted.
        assertThat(budgets.wanted(both)).hasSize(1)
        assertThat(budgets.wanted(both)).hasSize(1)
    }

    @Test
    fun `Lattice - the share sheet is told what a share would be held to, and nothing is kept for the card`() {
        val budgets = PublicationBudgets()
        assertThat(budgets.screenLimit(1920, 1080, 6_635_520)).isNull()
        budgets.budget = MatrixRtcServerBudget(mbps = 20.0, viewers = 8)
        assertThat(budgets.screenLimit(1920, 1080, 6_635_520)).isEqualTo(2_500_000)
        assertThat(budgets.limitOf(SCREEN_SHARE)).isNull()
        // Beside the camera as it sends, with the sound taken off first.
        budgets.cameraEncoding(1280, 720, MatrixRtcVideoCodec.VP8)
        assertThat(budgets.screenLimit(1920, 1080, 6_635_520, audioBps = 160_000))
            .isEqualTo(
                serverMemberBudget(
                    viewers = 8,
                    budgetMbps = 20.0,
                    share = BudgetedTrack(6_635_520, 1920L * 1080),
                    camera = BudgetedTrack(3_000_000, 1280L * 720),
                    audio = 160_000,
                ).share
            )
        // Not lowered: no line.
        budgets.budget = MatrixRtcServerBudget(mbps = 300.0, viewers = 2)
        assertThat(budgets.screenLimit(1920, 1080, 6_635_520)).isNull()
    }

    @Test
    fun `Lattice - while a share runs the sheet's line counts the people who see it`() {
        val budgets = PublicationBudgets().apply { budget = MatrixRtcServerBudget(mbps = 20.0, viewers = 9, shareViewers = 1) }
        assertThat(budgets.screenLimit(1920, 1080, 6_000_000)).isEqualTo(2_222_222)
        budgets.screenEncoding(1920, 1080, chosen = 6_000_000, framesPerSecond = 30)
        assertThat(budgets.screenLimit(1920, 1080, 6_000_000)).isNull()
        assertThat(budgets.screenLimit(2560, 1440, 30_000_000)).isEqualTo(20_000_000)
    }

    @Test
    fun `a budget never raises what would be sent, and then has no line`() {
        val budgets = PublicationBudgets().apply { budget = MatrixRtcServerBudget(mbps = 300.0, viewers = 2) }
        assertThat(budgets.cameraEncoding(1280, 720, MatrixRtcVideoCodec.AV1)).isNull()
        val share = budgets.screenEncoding(1080, 2400, chosen = 8_294_400, framesPerSecond = 30)
        assertThat(share.maxBitrateBps).isEqualTo(8_294_400uL)
        assertThat(budgets.limitOf(CAMERA)).isNull()
        assertThat(budgets.limitOf(SCREEN_SHARE)).isNull()
        // Nor a share already under the floor of its size.
        budgets.forget(CAMERA)
        budgets.budget = MatrixRtcServerBudget(mbps = 1.0, viewers = 40)
        assertThat(budgets.screenEncoding(1920, 1080, chosen = 1_200_000, framesPerSecond = 15).maxBitrateBps).isEqualTo(1_200_000uL)
        assertThat(budgets.limitOf(SCREEN_SHARE)).isNull()
    }
}
