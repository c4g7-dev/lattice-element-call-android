/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.rtc.media

import com.google.common.truth.Truth.assertThat
import io.element.android.call.api.rtc.MatrixRtcVoiceGate
import org.junit.Test
import kotlin.math.pow
import kotlin.math.roundToInt

/** Lattice: the voice gate, held to the desktop's numbers (`element-call/src/voice/gate.ts` and its tests). */
class VoiceGateTest {
    private val manual = MatrixRtcVoiceGate(isPushToTalk = false, isThresholdAutomatic = false, thresholdDb = -50f, isTransmitting = false)

    @Test
    fun `the defaults are the desktop's`() {
        assertThat(VoiceGate.HOLD_MS).isEqualTo(220)
        assertThat(VoiceGate.ATTACK_MS).isEqualTo(2)
        assertThat(VoiceGate.RELEASE_MS).isEqualTo(40)
        assertThat(VoiceGate.AUTO_MARGIN_DB).isEqualTo(14f)
        assertThat(VoiceGate.AUTO_MIN_THRESHOLD_DB).isEqualTo(-70f)
        assertThat(VoiceGate.AUTO_MAX_THRESHOLD_DB).isEqualTo(-26f)
        assertThat(VoiceGate.METER_INTERVAL_MS).isEqualTo(50)
        assertThat(MatrixRtcVoiceGate.DEFAULT.thresholdDb).isEqualTo(-50f)
        assertThat(MatrixRtcVoiceGate.DEFAULT.isThresholdAutomatic).isTrue()
    }

    @Test
    fun `below the threshold the frame is sent as digital silence`() {
        val gate = VoiceGate().apply { setParams(manual) }
        val frame = frameAt(-60f)

        assertThat(gate.process(frame)).isEqualTo(VoiceGate.Outcome.CLOSED)
        assertThat(frame.all { it == 0.toByte() }).isTrue()
        assertThat(gate.isOpen).isFalse()
    }

    @Test
    fun `a voice at the threshold opens it from the frame's start, then lets it through untouched`() {
        val gate = VoiceGate().apply { setParams(manual) }

        val first = frameAt(-50f)
        assertThat(gate.process(first)).isEqualTo(VoiceGate.Outcome.FADING)
        // Opened within its 2 ms: the rest of the frame is whole.
        val attackSamples = 48_000 * VoiceGate.ATTACK_MS / 1000
        assertThat(sampleAt(first, attackSamples + 1)).isEqualTo(sampleAt(frameAt(-50f), attackSamples + 1))

        val second = frameAt(-30f)
        assertThat(gate.process(second)).isEqualTo(VoiceGate.Outcome.OPEN)
        assertThat(second).isEqualTo(frameAt(-30f))
    }

    @Test
    fun `it holds 220 ms after the voice, then fades out over 40 ms`() {
        val gate = VoiceGate().apply { setParams(manual) }
        repeat(5) { gate.process(frameAt(-30f)) }

        // Quiet but not silent: the room, under the threshold.
        val outcomes = List(30) { gate.process(frameAt(-70f)) }

        // 210 ms after the voice the frames still go through whole; at 220 ms the hold is over.
        assertThat(outcomes.take(21).toSet()).containsExactly(VoiceGate.Outcome.OPEN)
        assertThat(outcomes[21]).isEqualTo(VoiceGate.Outcome.FADING)
        // Faded within 40 ms (and a frame for the rounding), then silence.
        val closedFrom = outcomes.indexOf(VoiceGate.Outcome.CLOSED)
        assertThat(closedFrom).isIn(25..26)
        assertThat(outcomes.drop(closedFrom).toSet()).containsExactly(VoiceGate.Outcome.CLOSED)
    }

    @Test
    fun `a word within the hold keeps it open`() {
        val gate = VoiceGate().apply { setParams(manual) }
        gate.process(frameAt(-30f))
        repeat(3) {
            repeat(20) { assertThat(gate.process(frameAt(-70f))).isEqualTo(VoiceGate.Outcome.OPEN) }
            assertThat(gate.process(frameAt(-35f))).isEqualTo(VoiceGate.Outcome.OPEN)
        }
    }

    @Test
    fun `the automatic threshold sits 14 dB over the room's noise`() {
        val gate = VoiceGate()
        // Two seconds of a room at -60 dB: the quietest moment, 2 dB above it as the noise's average lies.
        repeat(200) { gate.process(frameAt(-60f)) }

        assertThat(gate.noiseFloorDb).isWithin(0.5f).of(-58f)
        assertThat(gate.thresholdDb).isWithin(0.5f).of(-44f)
        assertThat(gate.isOpen).isFalse()
        assertThat(gate.process(frameAt(-48f))).isEqualTo(VoiceGate.Outcome.CLOSED)
        assertThat(gate.process(frameAt(-40f))).isEqualTo(VoiceGate.Outcome.FADING)
    }

    @Test
    fun `the automatic threshold stays between -70 and -26 dB`() {
        val loud = VoiceGate()
        repeat(200) { loud.process(frameAt(-20f)) }
        assertThat(loud.thresholdDb).isEqualTo(-26f)

        val still = VoiceGate()
        repeat(200) { still.process(frameAt(-95f)) }
        assertThat(still.thresholdDb).isEqualTo(-70f)
    }

    @Test
    fun `digital silence teaches the floor nothing`() {
        val gate = VoiceGate()
        repeat(200) { gate.process(ByteArray(AudioFormat.BYTES_PER_FRAME)) }
        assertThat(gate.noiseFloorDb).isEqualTo(-60f)
        assertThat(gate.thresholdDb).isEqualTo(-46f)
    }

    @Test
    fun `a hand-set threshold wins over the noise`() {
        val gate = VoiceGate().apply { setParams(manual.copy(thresholdDb = -80f)) }
        repeat(200) { gate.process(frameAt(-60f)) }
        assertThat(gate.thresholdDb).isEqualTo(-80f)
        assertThat(gate.isOpen).isTrue()
    }

    @Test
    fun `push to talk is open exactly while it transmits, whatever the level`() {
        val gate = VoiceGate().apply {
            setParams(
            MatrixRtcVoiceGate(isPushToTalk = true, isThresholdAutomatic = true, thresholdDb = -50f, isTransmitting = false)
        )
        }
        assertThat(gate.process(frameAt(-10f))).isEqualTo(VoiceGate.Outcome.CLOSED)

        gate.setParams(MatrixRtcVoiceGate(isPushToTalk = true, isThresholdAutomatic = true, thresholdDb = -50f, isTransmitting = true))
        assertThat(gate.process(frameAt(-90f))).isEqualTo(VoiceGate.Outcome.FADING)
        assertThat(gate.process(frameAt(-90f))).isEqualTo(VoiceGate.Outcome.OPEN)

        // Let go: no hold, push to talk has its own release delay; faded out over 40 ms.
        gate.setParams(MatrixRtcVoiceGate(isPushToTalk = true, isThresholdAutomatic = true, thresholdDb = -50f, isTransmitting = false))
        val outcomes = List(6) { gate.process(frameAt(-10f)) }
        assertThat(outcomes.first()).isEqualTo(VoiceGate.Outcome.FADING)
        assertThat(outcomes.last()).isEqualTo(VoiceGate.Outcome.CLOSED)
    }

    @Test
    fun `the meter reads the loudest moment since it was last read, and whether the gate was open`() {
        val gate = VoiceGate().apply { setParams(manual) }
        gate.process(frameAt(-30f))
        gate.process(frameAt(-70f))

        val reading = gate.takeMeter()
        assertThat(reading.levelDb).isWithin(0.5f).of(-30f)
        assertThat(reading.isOpen).isTrue()
        assertThat(reading.thresholdDb).isEqualTo(-50f)

        // Starts over: nothing heard since.
        val next = gate.takeMeter()
        assertThat(next.levelDb).isEqualTo(VoiceGate.SILENCE_DB)
        assertThat(next.isOpen).isFalse()
    }

    @Test
    fun `a threshold out of range is brought within it`() {
        assertThat(VoiceGate.clampThresholdDb(10f)).isEqualTo(0f)
        assertThat(VoiceGate.clampThresholdDb(-200f)).isEqualTo(-100f)
        assertThat(VoiceGate.clampThresholdDb(Float.NaN)).isEqualTo(-50f)
    }

    /** A 10 ms frame of a square wave whose RMS is [db] dBFS: a level, nothing else. */
    private fun frameAt(db: Float): ByteArray {
        val amplitude = (32_768.0 * 10.0.pow(db / 20.0)).roundToInt().coerceIn(1, Short.MAX_VALUE.toInt())
        val frame = ByteArray(AudioFormat.BYTES_PER_FRAME)
        for (index in 0 until frame.size / 2) {
            val value = if (index % 2 == 0) amplitude else -amplitude
            frame[index * 2] = (value and 0xFF).toByte()
            frame[index * 2 + 1] = (value shr 8).toByte()
        }
        return frame
    }

    private fun sampleAt(frame: ByteArray, index: Int): Int = frame[index * 2 + 1].toInt() shl 8 or (frame[index * 2].toInt() and 0xFF)
}
