/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.rtc.media

import com.google.common.truth.Truth.assertThat
import io.element.android.call.api.rtc.MatrixRtcScreenShareOptions
import io.element.android.call.api.rtc.MatrixRtcScreenSharePreset
import io.element.android.call.impl.rtc.media.ShareFormatChange.AudioStep
import org.junit.Test

/** Lattice: the steps a running share takes from one choice in its sheet to another, none of which stops it. */
class ShareFormatTest {
    /** A 1080 by 2400 phone, captured at the long edge [maxEdge] asks for, at most its own. */
    private fun capturedAt(maxEdge: Int): Pair<Int, Int> {
        val scale = minOf(1.0, maxEdge / 2400.0)
        return (1080 * scale).toInt() / 2 * 2 to (2400 * scale).toInt() / 2 * 2
    }

    private fun format(options: MatrixRtcScreenShareOptions) = options.normalized().let { ShareFormat.of(it, capturedAt(it.maxEdge)) }

    private fun change(from: MatrixRtcScreenShareOptions, to: MatrixRtcScreenShareOptions) = ShareFormatChange.between(format(from), format(to))

    private val text = MatrixRtcScreenShareOptions.DEFAULT.withPreset(MatrixRtcScreenSharePreset.TEXT)

    @Test
    fun `a format is the capture's size, its rate, the bitrate they make and the audio`() {
        val format = format(text)
        assertThat(format).isEqualTo(
            ShareFormat(
                width = 1080,
                height = 2400,
                framesPerSecond = 30,
                bitrate = VideoFormat.screenBitrate(1080, 2400, 30),
                sharesDeviceAudio = true,
                audioBitrate = 160_000,
            )
        )
    }

    @Test
    fun `the same choice again changes nothing`() {
        assertThat(change(text, text).isNone).isTrue()
        // A stored value from elsewhere that normalises to the same is the same.
        assertThat(change(text, text.copy(maxEdge = 2500, framesPerSecond = 31)).isNone).isTrue()
    }

    @Test
    fun `Motion resizes the capture and encodes anew, the audio kept`() {
        val step = change(text, text.withPreset(MatrixRtcScreenSharePreset.MOTION))
        assertThat(step).isEqualTo(ShareFormatChange(resizesCapture = true, reencodes = true, audio = AudioStep.KEEP))
    }

    @Test
    fun `Low bandwidth resizes the capture and encodes anew`() {
        val step = change(text, text.withPreset(MatrixRtcScreenSharePreset.LOW_BANDWIDTH))
        assertThat(step.resizesCapture).isTrue()
        assertThat(step.reencodes).isTrue()
        assertThat(format(text.withPreset(MatrixRtcScreenSharePreset.LOW_BANDWIDTH)).let { it.width to it.height }).isEqualTo(576 to 1280)
    }

    @Test
    fun `a frame rate alone encodes anew at the same size`() {
        val step = change(text, text.copy(framesPerSecond = 60))
        assertThat(step).isEqualTo(ShareFormatChange(resizesCapture = false, reencodes = true, audio = AudioStep.KEEP))
    }

    @Test
    fun `a resolution larger than the screen is the screen's own size, and nothing changes`() {
        // The phone's long edge is 2400: 2560 and anything above it capture the same picture.
        val big = text.copy(maxEdge = 2560)
        assertThat(format(big)).isEqualTo(format(text))
        assertThat(change(text, big).isNone).isTrue()
    }

    @Test
    fun `the phone's audio is published beside the share, retracted, or published again at another bitrate`() {
        val silent = text.copy(sharesDeviceAudio = false)
        assertThat(change(text, silent)).isEqualTo(ShareFormatChange(resizesCapture = false, reencodes = false, audio = AudioStep.STOP))
        assertThat(change(silent, text)).isEqualTo(ShareFormatChange(resizesCapture = false, reencodes = false, audio = AudioStep.START))
        assertThat(change(text, text.copy(audioBitrate = 192_000)).audio).isEqualTo(AudioStep.RESTART)
        // The bitrate of audio that is not sent is nothing to change.
        assertThat(change(silent, silent.copy(audioBitrate = 192_000)).isNone).isTrue()
    }

    @Test
    fun `every choice of the sheet reaches every other in steps on what runs`() {
        val choices = buildList {
            for (maxEdge in MatrixRtcScreenShareOptions.MAX_EDGES) {
                for (framesPerSecond in MatrixRtcScreenShareOptions.FRAME_RATES) {
                    for (sharesDeviceAudio in listOf(true, false)) {
                        for (audioBitrate in MatrixRtcScreenShareOptions.AUDIO_BITRATES) {
                            add(MatrixRtcScreenShareOptions(maxEdge, framesPerSecond, sharesDeviceAudio, audioBitrate))
                        }
                    }
                }
            }
        }
        for (from in choices) {
            for (to in choices) {
                val a = format(from)
                val b = format(to)
                val step = ShareFormatChange.between(a, b)
                // Nothing to do exactly when nothing differs that is sent.
                val sameAudio = a.sharesDeviceAudio == b.sharesDeviceAudio && (!b.sharesDeviceAudio || a.audioBitrate == b.audioBitrate)
                val same = a.width == b.width && a.height == b.height && a.bitrate == b.bitrate && a.framesPerSecond == b.framesPerSecond && sameAudio
                assertThat(step.isNone).isEqualTo(same)
            }
        }
    }
}
