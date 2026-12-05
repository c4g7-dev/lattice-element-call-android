/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.rtc.media

import io.element.android.call.api.rtc.MatrixRtcServerBudget
import io.element.android.call.api.rtc.MatrixRtcVideoCodec
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * Lattice: the homeserver's budget for calls, applied to what we send as the desktop applies it.
 *
 * The media server sends a copy of our screen share, and of our camera's top layer, to every viewer, so each gets the
 * budget divided by the viewers (one at the least). It never goes below a floor that keeps the picture usable,
 * 1.5 Mbit/s for 1080p and in proportion to the pixels for other sizes, and never above what would be sent without it:
 * the budget only ever lowers. The frame rate is left as it is.
 */
internal object ServerBudget {
    /** The least a server may publish, 1 kbit/s, and the most, 100 Gbit/s: anything else is a mistake, and no budget. */
    const val MIN_MBPS = 0.001
    const val MAX_MBPS = 100_000.0

    /** The pixels of a 1080p frame, which the floor is given for. */
    const val PIXELS_1080P = 1920L * 1080

    /** Below this a 1080p picture stops being usable; other sizes in proportion. */
    const val FLOOR_1080P_BPS = 1_500_000L

    /** [mbps] where it is a budget: a number from [MIN_MBPS] to [MAX_MBPS]; null for anything else. */
    fun validMbps(mbps: Double?): Double? = mbps?.takeIf { it.isFinite() && it >= MIN_MBPS && it <= MAX_MBPS }

    /** The least the budget takes a picture of [pixels] down to; a size that is not known counts as 1080p. */
    fun floor(pixels: Long): Long {
        val known = if (pixels > 0) pixels else PIXELS_1080P
        return (FLOOR_1080P_BPS.toDouble() * known / PIXELS_1080P).roundToLong()
    }

    /**
     * The bitrate of a picture of [pixels] that would be sent at [chosen] bit/s, under a budget of [budgetMbps] shared by
     * [viewers]: `round(min(chosen, max(budget / max(1, viewers), floor)))`.
     */
    fun bitrate(chosen: Long, pixels: Long, viewers: Int, budgetMbps: Double): Long {
        val perViewer = budgetMbps * 1_000_000 / max(1, viewers)
        return min(chosen.toDouble(), max(perViewer, floor(pixels).toDouble())).roundToLong()
    }

    /**
     * What [budget] holds a picture of [width] by [height] that would be sent at [chosen] bit/s to, or null where there
     * is no budget or it does not lower it.
     */
    fun limit(chosen: Long, width: Int, height: Int, budget: MatrixRtcServerBudget?): Long? {
        if (budget == null) return null
        val mbps = validMbps(budget.mbps) ?: return null
        return bitrate(chosen, width.toLong() * height, budget.viewers, mbps).takeIf { it < chosen }
    }
}

/**
 * Lattice: the bitrate LiveKit gives a camera's top layer when it is told none, as the core's LiveKit computes it
 * (`compute_appropriate_encoding`): the first of its presets for the picture's shape that is wider than the picture's
 * long edge, less for VP9 and AV1. What the camera is sent at without the server's budget, so what the budget lowers.
 */
internal object CameraDefaultBitrate {
    private data class Preset(val width: Int, val bitsPerSecond: Long)

    private val WIDE = listOf(
        Preset(160, 90_000),
        Preset(320, 160_000),
        Preset(384, 180_000),
        Preset(640, 450_000),
        Preset(960, 800_000),
        Preset(1280, 1_700_000),
        Preset(1920, 3_000_000),
        Preset(2560, 5_000_000),
        Preset(3840, 8_000_000),
    )

    private val FOUR_THREE = listOf(
        Preset(160, 80_000),
        Preset(240, 100_000),
        Preset(320, 150_000),
        Preset(480, 225_000),
        Preset(640, 300_000),
        Preset(720, 450_000),
        Preset(960, 1_500_000),
        Preset(1440, 2_500_000),
        Preset(1920, 3_500_000),
    )

    private const val VP9_SHARE = 0.85f
    private const val AV1_SHARE = 0.7f

    fun of(width: Int, height: Int, codec: MatrixRtcVideoCodec): Long {
        val aspect = max(width, height).toFloat() / min(width, height).coerceAtLeast(1)
        val presets = if (abs(aspect - 16f / 9f) < abs(aspect - 4f / 3f)) WIDE else FOUR_THREE
        val size = max(width, height)
        // As LiveKit does: the last preset looked at, which is the first wider than the picture, or the widest.
        val preset = presets.firstOrNull { it.width > size } ?: presets.last()
        return when (codec) {
            MatrixRtcVideoCodec.VP9 -> (preset.bitsPerSecond.toFloat() * VP9_SHARE).toLong()
            MatrixRtcVideoCodec.AV1 -> (preset.bitsPerSecond.toFloat() * AV1_SHARE).toLong()
            MatrixRtcVideoCodec.AUTO, MatrixRtcVideoCodec.VP8, MatrixRtcVideoCodec.H264 -> preset.bitsPerSecond
        }
    }
}
