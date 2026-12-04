/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.connection

import com.google.common.truth.Truth.assertThat
import io.element.android.call.api.ElementCallConnectionQuality
import io.element.android.call.api.ElementCallVideoSend
import io.element.android.call.api.rtc.MatrixRtcQualityLimitation
import io.element.android.call.api.rtc.MatrixRtcReceiveStats
import io.element.android.call.api.rtc.MatrixRtcSendLayer
import io.element.android.call.api.rtc.MatrixRtcSendStats
import io.element.android.call.api.rtc.MatrixRtcStreamKind
import io.element.android.call.api.rtc.MatrixRtcStreamRef
import io.element.android.call.api.rtc.MatrixRtcVideoCodec
import org.junit.Test

class CallConnectionMeterTest {
    private val voice = MatrixRtcStreamRef("aRemoteMemberId", MatrixRtcStreamKind.MICROPHONE)
    private val camera = MatrixRtcStreamRef("aRemoteMemberId", MatrixRtcStreamKind.CAMERA)
    private val otherVoice = MatrixRtcStreamRef("anotherMemberId", MatrixRtcStreamKind.MICROPHONE)

    @Test
    fun `the quality follows the desktop's limits, and what is not known counts as fine`() {
        assertThat(connectionQuality(null, null)).isEqualTo(ElementCallConnectionQuality.GOOD)
        assertThat(connectionQuality(119f, 1.9f)).isEqualTo(ElementCallConnectionQuality.GOOD)
        assertThat(connectionQuality(120f, 0f)).isEqualTo(ElementCallConnectionQuality.FAIR)
        assertThat(connectionQuality(20f, 2f)).isEqualTo(ElementCallConnectionQuality.FAIR)
        assertThat(connectionQuality(249f, 5.9f)).isEqualTo(ElementCallConnectionQuality.FAIR)
        assertThat(connectionQuality(250f, 0f)).isEqualTo(ElementCallConnectionQuality.POOR)
        assertThat(connectionQuality(null, 6f)).isEqualTo(ElementCallConnectionQuality.POOR)
    }

    @Test
    fun `nothing is read before anything was measured`() {
        val meter = CallConnectionMeter()
        assertThat(meter.reading(0, isEndToEndEncrypted = null, videoCodec = null)).isNull()
        // One reading of the counters has nothing to compare with: still nothing measured.
        meter.onReceiveStats(0, mapOf(voice to stats(received = 100)))
        assertThat(meter.reading(0, isEndToEndEncrypted = null, videoCodec = null)).isNull()
    }

    @Test
    fun `the loss is of what moved over the window, and a counter going back is no loss`() {
        val meter = CallConnectionMeter()
        meter.onReceiveStats(0, mapOf(voice to stats(received = 1_000, lost = 10)))
        meter.onReceiveStats(1_000, mapOf(voice to stats(received = 1_097, lost = 13)))
        assertThat(meter.reading(1_000, null, null)!!.lossInPercent).isWithin(0.001f).of(3f)

        // The core's delta went back: nothing more lost, 100 received.
        meter.onReceiveStats(2_000, mapOf(voice to stats(received = 1_197, lost = 11)))
        assertThat(meter.reading(2_000, null, null)!!.lossInPercent).isWithin(0.001f).of(1.5f)

        // Six seconds on, the lost packets have left the window.
        for (second in 3..8) meter.onReceiveStats(second * 1_000L, mapOf(voice to stats(received = 1_197L + (second - 2) * 100, lost = 11)))
        val reading = meter.reading(8_000, null, null)!!
        assertThat(reading.lossInPercent).isEqualTo(0f)
        assertThat(reading.quality).isEqualTo(ElementCallConnectionQuality.GOOD)
    }

    @Test
    fun `a stream that arrives has no move to tell until its second reading`() {
        val meter = CallConnectionMeter()
        meter.onReceiveStats(0, mapOf(voice to stats(received = 100)))
        meter.onReceiveStats(1_000, mapOf(voice to stats(received = 200), otherVoice to stats(received = 5_000, lost = 4_000)))
        assertThat(meter.reading(1_000, null, null)!!.lossInPercent).isEqualTo(0f)
    }

    @Test
    fun `the jitter is the worst of the voices heard, never of a muted one or of a camera`() {
        val meter = CallConnectionMeter()
        meter.onReceiveStats(0, mapOf(voice to stats(received = 100), otherVoice to stats(received = 100), camera to stats(received = 100)))
        meter.onReceiveStats(
            1_000,
            mapOf(
                voice to stats(received = 150, jitter = 0.004),
                // Muted: its counters did not move, its last jitter says nothing about now.
                otherVoice to stats(received = 100, jitter = 0.300),
                camera to stats(received = 400, jitter = 0.090),
            ),
        )
        assertThat(meter.reading(1_000, null, null)!!.jitterMs).isEqualTo(4)
    }

    @Test
    fun `the pings make a minute, one value a second, that holds until the next and keeps the gaps`() {
        val meter = CallConnectionMeter()
        meter.onPing(0, 40)
        meter.onPing(5_000, null)
        meter.onPing(10_000, 60)
        val reading = meter.reading(10_000, null, null)!!
        assertThat(reading.pingHistory).hasSize(PING_HISTORY_SECONDS)
        // The last eleven seconds: 40 for five, a gap for five, then 60 now; before the first ping, nothing.
        assertThat(reading.pingHistory.takeLast(11)).containsExactly(40, 40, 40, 40, 40, null, null, null, null, null, 60).inOrder()
        assertThat(reading.pingHistory.take(PING_HISTORY_SECONDS - 11).all { it == null }).isTrue()
        assertThat(reading.pingMs).isEqualTo(60)
        assertThat(reading.averagePingMs).isEqualTo((40 * 5 + 60) / 6)
    }

    @Test
    fun `a ping older than the minute still says what held when it began, and no more`() {
        val meter = CallConnectionMeter()
        meter.onPing(0, 30)
        meter.onPing(90_000, 50)
        val history = meter.reading(90_000, null, null)!!.pingHistory
        assertThat(history.first()).isEqualTo(30)
        assertThat(history.last()).isEqualTo(50)
    }

    @Test
    fun `the bars take the pings of the window, so one slow answer among fast ones does not turn them`() {
        val meter = CallConnectionMeter()
        meter.onPing(0, 60)
        meter.onPing(1_000, 60)
        meter.onPing(2_000, 200)
        assertThat(meter.reading(2_000, null, null)!!.quality).isEqualTo(ElementCallConnectionQuality.GOOD)
        meter.onPing(3_000, 260)
        meter.onPing(4_000, 260)
        assertThat(meter.reading(4_000, null, null)!!.quality).isEqualTo(ElementCallConnectionQuality.FAIR)
    }

    @Test
    fun `what our camera sends is its largest layer that is sent, and the bits of all of them`() {
        val meter = CallConnectionMeter()
        meter.onPing(0, 30)
        meter.onSendStats(0, MatrixRtcStreamKind.CAMERA, sendStats(fullBytes = 100_000, halfBytes = 20_000))
        assertThat(meter.reading(0, true, MatrixRtcVideoCodec.VP8)!!.camera)
            .isEqualTo(
                ElementCallVideoSend(width = 640, height = 360, framesPerSecond = 30, bitsPerSecond = null, limitation = MatrixRtcQualityLimitation.NONE)
            )

        meter.onSendStats(1_000, MatrixRtcStreamKind.CAMERA, sendStats(fullBytes = 200_000, halfBytes = 70_000))
        val reading = meter.reading(1_000, true, MatrixRtcVideoCodec.VP8)!!
        assertThat(reading.camera?.bitsPerSecond).isEqualTo(150_000L * 8)
        assertThat(reading.videoCodec).isEqualTo(MatrixRtcVideoCodec.VP8)
        assertThat(reading.isEndToEndEncrypted).isTrue()
        assertThat(reading.screenShare).isNull()

        // Turned off: nothing sent, nothing shown.
        meter.onSendStats(2_000, MatrixRtcStreamKind.CAMERA, null)
        assertThat(meter.reading(2_000, true, MatrixRtcVideoCodec.VP8)!!.camera).isNull()
    }

    @Test
    fun `forgetting what was sent starts the bitrate over`() {
        val meter = CallConnectionMeter()
        meter.onPing(0, 30)
        meter.onSendStats(0, MatrixRtcStreamKind.SCREEN_SHARE, sendStats(fullBytes = 100_000, halfBytes = 0, isFullActive = true))
        meter.forgetSending()
        assertThat(meter.reading(0, null, null)!!.screenShare).isNull()
        meter.onSendStats(1_000, MatrixRtcStreamKind.SCREEN_SHARE, sendStats(fullBytes = 900_000, halfBytes = 0, isFullActive = true))
        assertThat(meter.reading(1_000, null, null)!!.screenShare?.bitsPerSecond).isNull()
    }

    private fun stats(received: Long, lost: Long = 0, jitter: Double = 0.0) = MatrixRtcReceiveStats(
        packetsReceived = received,
        packetsLost = lost,
        bytesReceived = received * 100,
        jitter = jitter,
        framesDecoded = 0,
        framesDropped = 0,
        totalSamplesReceived = 0,
        concealedSamples = 0,
        silentConcealedSamples = 0,
        concealmentEvents = 0,
    )

    /** Two layers: the full one, off unless [isFullActive], and the half one. */
    private fun sendStats(fullBytes: Long, halfBytes: Long, isFullActive: Boolean = false) = MatrixRtcSendStats(
        layers = listOf(
            MatrixRtcSendLayer("f", 1280, 720, 30.0, fullBytes, isActive = isFullActive, qualityLimitation = MatrixRtcQualityLimitation.NONE),
            MatrixRtcSendLayer("h", 640, 360, 29.7, halfBytes, isActive = !isFullActive, qualityLimitation = MatrixRtcQualityLimitation.NONE),
        ),
    )
}
