/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.api.rtc

/**
 * Lattice: the share sheet's three starting points, as Lattice's desktop offers them. Each sets the resolution and the frame
 * rate, which can still be changed one by one; the options are a preset's only while both are its own.
 */
enum class MatrixRtcScreenSharePreset(val maxEdge: Int, val framesPerSecond: Int) {
    /** Text and interfaces: up to 1440p, at 30 fps. */
    TEXT(maxEdge = 2560, framesPerSecond = 30),

    /** Video and games: up to 1080p at 60 fps, with a higher bitrate. */
    MOTION(maxEdge = 1920, framesPerSecond = 60),

    /** A thin uplink: up to 720p at 15 fps. */
    LOW_BANDWIDTH(maxEdge = 1280, framesPerSecond = 15),
    ;

    companion object {
        /** The preset [options] are, or null where their resolution and frame rate were chosen apart. */
        fun of(options: MatrixRtcScreenShareOptions): MatrixRtcScreenSharePreset? =
            entries.firstOrNull { it.maxEdge == options.maxEdge && it.framesPerSecond == options.framesPerSecond }
    }
}
