/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.api.rtc

/**
 * Lattice: the size the camera is sent at, chosen by the user and read at each join.
 *
 * 720p is the default on a phone. Lattice's desktop sends 1080p at 6 Mbit/s, but on a phone that means capturing and
 * encoding more than twice the pixels for the length of a call, which makes it warm and drains it faster; 1080p is there
 * for whoever wants it.
 *
 * @property shortEdge the short edge of the published picture, in pixels. A camera that cannot reach it is sent at the
 * closest size it has.
 * @property maxBitrateBps what the top layer is sent at, at most, in bit/s; null for what LiveKit gives the size. Only where
 * the camera reaches [shortEdge], and the server's budget can hold it lower.
 */
enum class MatrixRtcCameraResolution(val shortEdge: Int, val maxBitrateBps: Long?) {
    /** 720 on the short edge, at the bitrate LiveKit gives it. */
    HD_720P(shortEdge = 720, maxBitrateBps = null),

    /** 1080 on the short edge at up to 6 Mbit/s, as Lattice's desktop sends its camera. */
    FULL_HD_1080P(shortEdge = 1080, maxBitrateBps = 6_000_000),
    ;

    companion object {
        val DEFAULT = HD_720P
    }
}
