/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.rtc.media

import io.element.android.call.api.rtc.MatrixRtcCameraResolution
import io.element.android.call.api.rtc.MatrixRtcServerBudget
import io.element.android.call.api.rtc.MatrixRtcStreamKind
import io.element.android.call.api.rtc.MatrixRtcVideoCodec
import org.matrix.rtc.FfiVideoEncodingLimits
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap

/**
 * Lattice: the server's budget as our video publications are made under it: the budget and the viewers the controller
 * last said, and what each publication was held to, for as long as it lasts. The core sets a publication's encoding
 * when it publishes it and cannot change it afterwards, so what a publication was held to is what it is sent at.
 */
internal class PublicationBudgets {
    /** The server's budget and our viewers now; null without a budget. */
    @Volatile
    var budget: MatrixRtcServerBudget? = null

    private val limits = ConcurrentHashMap<MatrixRtcStreamKind, Long>()

    /**
     * The encoding of the camera's publication, [width] by [height]: its top layer held to the budget where that lowers
     * what LiveKit would send it at, its frame rate LiveKit's own. Null where the budget does not lower it, which leaves
     * the encoding to the core, as upstream.
     *
     * Lattice: at [resolution]'s own bitrate where it has one and the camera reaches its size (1080p at 6 Mbit/s), held to
     * the budget the same way.
     */
    fun cameraEncoding(
        width: Int,
        height: Int,
        codec: MatrixRtcVideoCodec,
        resolution: MatrixRtcCameraResolution = MatrixRtcCameraResolution.DEFAULT,
    ): FfiVideoEncodingLimits? {
        val own = resolution.maxBitrateBps?.takeIf { minOf(width, height) >= resolution.shortEdge }
        val bitrate = hold(MatrixRtcStreamKind.CAMERA, width, height, chosen = own ?: CameraDefaultBitrate.of(width, height, codec)) ?: own
        return bitrate?.let { FfiVideoEncodingLimits(maxBitrateBps = it.toULong(), maxFramerate = null) }
    }

    /** The encoding of a screen share of [width] by [height] at [chosen] bit/s and [framesPerSecond]: held to the budget where that lowers it. */
    fun screenEncoding(width: Int, height: Int, chosen: Long, framesPerSecond: Int): FfiVideoEncodingLimits {
        val bitrate = hold(MatrixRtcStreamKind.SCREEN_SHARE, width, height, chosen) ?: chosen
        return FfiVideoEncodingLimits(maxBitrateBps = bitrate.toULong(), maxFramerate = framesPerSecond.toUInt())
    }

    /** What the budget held the publication of [kind] to, in bit/s; null where it did not lower it, or there is none. */
    fun limitOf(kind: MatrixRtcStreamKind): Long? = limits[kind]

    /**
     * Lattice: what the budget would hold a share of [width] by [height] at [chosen] bit/s to, were it started now; null where
     * it would not lower it. Asked before a share, so nothing is kept.
     */
    fun screenLimit(width: Int, height: Int, chosen: Long): Long? =
        ServerBudget.limit(chosen = chosen, width = width, height = height, budget = budget)

    /** The publication of [kind] is gone. */
    fun forget(kind: MatrixRtcStreamKind) {
        limits.remove(kind)
    }

    fun clear() = limits.clear()

    /** What the budget holds a publication of [kind] to, kept for [limitOf]; null where it does not lower [chosen]. */
    private fun hold(kind: MatrixRtcStreamKind, width: Int, height: Int, chosen: Long): Long? {
        val budget = budget
        val limit = ServerBudget.limit(chosen = chosen, width = width, height = height, budget = budget)
        if (limit != null) {
            limits[kind] = limit
            Timber.i("MatrixRTC: the server's ${budget?.mbps} Mbit/s for ${budget?.viewers} viewer(s) holds the $kind to ${limit / 1000} kbit/s")
        } else {
            limits.remove(kind)
        }
        return limit
    }
}
