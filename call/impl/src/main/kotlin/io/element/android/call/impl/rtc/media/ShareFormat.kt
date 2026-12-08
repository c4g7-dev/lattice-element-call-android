/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.rtc.media

import io.element.android.call.api.rtc.MatrixRtcScreenShareOptions

/**
 * Lattice: what a running screen share sends: the capture's size and frame rate, the bitrate it is encoded at without
 * the server's budget, and whether the phone's audio goes with it, at which bitrate.
 */
internal data class ShareFormat(
    val width: Int,
    val height: Int,
    val framesPerSecond: Int,
    val bitrate: Long,
    val sharesDeviceAudio: Boolean,
    val audioBitrate: Int,
) {
    companion object {
        /** What [options], normalised, make of a screen captured at [size]. */
        fun of(options: MatrixRtcScreenShareOptions, size: Pair<Int, Int>): ShareFormat {
            val (width, height) = size
            return ShareFormat(
                width = width,
                height = height,
                framesPerSecond = options.framesPerSecond,
                bitrate = VideoFormat.screenBitrate(width, height, options.framesPerSecond),
                sharesDeviceAudio = options.sharesDeviceAudio,
                audioBitrate = options.audioBitrate,
            )
        }
    }
}

/**
 * Lattice: the steps from one format of a running share to another, each taken on what already runs, so that viewers
 * keep watching: the same projection captures at another size, the same publication is encoded otherwise, and only the
 * phone's audio, a publication of its own, is published, retracted or published again beside it.
 */
internal data class ShareFormatChange(
    /** The capture to the new size. */
    val resizesCapture: Boolean,
    /** The encoder to the new bitrate or frame rate. */
    val reencodes: Boolean,
    val audio: AudioStep,
) {
    enum class AudioStep {
        KEEP,
        START,
        STOP,

        /** At another bitrate: an audio publication's encoding is set when it is published. */
        RESTART,
    }

    val isNone: Boolean get() = !resizesCapture && !reencodes && audio == AudioStep.KEEP

    companion object {
        fun between(from: ShareFormat, to: ShareFormat) = ShareFormatChange(
            resizesCapture = from.width != to.width || from.height != to.height,
            reencodes = from.bitrate != to.bitrate || from.framesPerSecond != to.framesPerSecond,
            audio = when {
                from.sharesDeviceAudio && !to.sharesDeviceAudio -> AudioStep.STOP
                !from.sharesDeviceAudio && to.sharesDeviceAudio -> AudioStep.START
                to.sharesDeviceAudio && from.audioBitrate != to.audioBitrate -> AudioStep.RESTART
                else -> AudioStep.KEEP
            },
        )
    }
}
