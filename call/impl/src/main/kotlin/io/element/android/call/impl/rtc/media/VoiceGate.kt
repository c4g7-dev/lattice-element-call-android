/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.rtc.media

import io.element.android.call.api.rtc.MatrixRtcVoiceGate
import io.element.android.call.api.rtc.MatrixRtcVoiceMeter
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Lattice: the voice gate, the desktop's (`element-call/src/voice/gate.ts`) to the number: what decides, one captured frame
 * (10 ms) at a time, whether the microphone is sent or silence is. Runs on the capture's own thread, one frame after the
 * other, and is not thread safe; [setParams] may be called from anywhere.
 *
 * Voice activity: the gate opens when the level reaches the threshold and stays open for [HOLD_MS] after it last did, so that
 * the end of a word and the pause between two are not cut. A frame is looked at whole before it is let through, and the gate
 * opens from the frame's start: a word that starts in the middle of a frame is not cut either, and nothing is delayed for it.
 *
 * Push to talk: the gate is open exactly while push to talk transmits (its release delay is push to talk's own).
 *
 * Closed, the frame becomes digital silence: nothing for the server's speaking detection to hear, so whoever speaks is shown
 * only while the gate is open.
 */
internal class VoiceGate(private val sampleRate: Int = AudioFormat.SAMPLE_RATE) {
    @Volatile
    private var params: MatrixRtcVoiceGate = MatrixRtcVoiceGate.DEFAULT

    private val holdSamples = (HOLD_MS / 1000.0 * sampleRate).roundToInt()
    private val attackStep = 1f / max(1.0, ATTACK_MS / 1000.0 * sampleRate).toFloat()
    private val releaseStep = 1f / max(1.0, RELEASE_MS / 1000.0 * sampleRate).toFloat()
    private val windowSamples = max(1, (DETECTOR_WINDOW_MS / 1000.0 * sampleRate).roundToInt())
    private var holdLeft = 0
    private var gain = 0f
    private var wantsOpen = false

    private val bucketSamples = (FLOOR_BUCKET_MS / 1000.0 * sampleRate).roundToInt()
    private val bucketCount = FLOOR_WINDOW_MS / FLOOR_BUCKET_MS
    private var bucketMin = Float.POSITIVE_INFINITY
    private var bucketFill = 0
    private val buckets = ArrayDeque<Float>()
    private var floorDb = INITIAL_FLOOR_DB
    private var isFloorKnown = false

    /** The loudest frame since [takeMeter] was last asked, and whether the gate was open then. */
    private var meterPeakDb = SILENCE_DB
    private var wasOpenSinceMeter = false

    fun setParams(params: MatrixRtcVoiceGate) {
        this.params = params.copy(thresholdDb = clampThresholdDb(params.thresholdDb))
    }

    /** The room's noise, as far as it is known yet. */
    val noiseFloorDb: Float get() = floorDb

    /** The threshold in force now: the hand-set one, or the one that follows the noise. */
    val thresholdDb: Float
        get() = params.let { if (it.isThresholdAutomatic) autoThresholdDb(floorDb) else it.thresholdDb }

    /** Whether the gate lets the voice through (or is opening, or closing). */
    val isOpen: Boolean get() = wantsOpen || gain > 0f

    /** What the level meter shows: the loudest moment since it was last asked, and whether the gate was open then. Starts over. */
    fun takeMeter(): MatrixRtcVoiceMeter = MatrixRtcVoiceMeter(
        levelDb = meterPeakDb,
        isOpen = wasOpenSinceMeter,
        thresholdDb = thresholdDb,
        noiseFloorDb = floorDb,
    ).also {
        meterPeakDb = SILENCE_DB
        wasOpenSinceMeter = false
    }

    /**
     * Gates one frame of little-endian PCM16 in place, as the FFI carries it: left as it is while open, silenced while closed,
     * faded while opening or closing.
     *
     * @return what the frame came out as.
     */
    fun process(frame: ByteArray): Outcome {
        val samples = frame.size / Short.SIZE_BYTES
        val levelDb = levelOf(frame, samples)
        decide(levelDb, samples)
        // The common cases at no cost: open throughout, or closed throughout.
        if (wantsOpen && gain == 1f) return Outcome.OPEN
        if (!wantsOpen && gain == 0f) {
            frame.fill(0)
            return Outcome.CLOSED
        }
        for (index in 0 until samples) {
            gain = if (wantsOpen) min(1f, gain + attackStep) else max(0f, gain - releaseStep)
            writeSample(frame, index, (readSample(frame, index) * gain).roundToInt())
        }
        return Outcome.FADING
    }

    /** Whether the frame of [samples] at [levelDb] opens, keeps open or closes the gate, as the desktop's `decide`. */
    private fun decide(levelDb: Float, samples: Int) {
        trackFloor(levelDb, samples)
        if (levelDb > meterPeakDb) meterPeakDb = levelDb
        val params = params
        if (params.isPushToTalk) {
            wantsOpen = params.isTransmitting
            holdLeft = 0
        } else if (levelDb >= thresholdDb) {
            // Without RNNoise there is no voice detection to ask: the level alone opens it, as the desktop's does
            // with any noise suppression but Strong.
            wantsOpen = true
            holdLeft = holdSamples
        } else if (wantsOpen) {
            holdLeft -= samples
            if (holdLeft <= 0) wantsOpen = false
        }
        if (wantsOpen) wasOpenSinceMeter = true
    }

    /** The level of the frame's loudest stretch of [DETECTOR_WINDOW_MS], in dBFS. */
    private fun levelOf(frame: ByteArray, samples: Int): Float {
        val window = min(windowSamples, samples)
        if (window <= 0) return SILENCE_DB
        var loudest = 0.0
        var start = 0
        while (start < samples) {
            val end = min(samples, start + window)
            var sum = 0.0
            for (index in start until end) {
                val sample = readSample(frame, index) / FULL_SCALE
                sum += sample * sample
            }
            val mean = sum / (end - start)
            if (mean > loudest) loudest = mean
            start += window
        }
        return toDb(sqrt(loudest))
    }

    /**
     * The noise floor: the quietest 100 ms of the last 1.6 s. Speech has pauses between words, so the floor stays at the
     * room's noise while somebody talks; a room that gets louder for good is followed within the window.
     */
    private fun trackFloor(levelDb: Float, samples: Int) {
        // Digital silence is a muted or stopped microphone, not a quiet room: a floor learnt from it would let the room's
        // noise through on unmuting.
        if (levelDb < NO_SIGNAL_DB) return
        if (levelDb < bucketMin) bucketMin = levelDb
        bucketFill += samples
        if (bucketFill < bucketSamples) return
        buckets.addLast(bucketMin)
        if (buckets.size > bucketCount) buckets.removeFirst()
        bucketMin = Float.POSITIVE_INFINITY
        bucketFill = 0
        val target = buckets.min() + FLOOR_BIAS_DB
        if (!isFloorKnown) {
            floorDb = target
            isFloorKnown = true
        } else {
            // Smoothed, so that the threshold does not jump about.
            floorDb += (target - floorDb) * FLOOR_SMOOTHING
        }
    }

    /** What a frame came out as: let through whole, silenced whole, or partly (opening or closing). */
    enum class Outcome { OPEN, CLOSED, FADING }

    companion object {
        /** How long the gate stays open after the level last reached the threshold. */
        const val HOLD_MS = 220

        /** How long opening takes, from the start of the frame that opens it: no click. */
        const val ATTACK_MS = 2

        /** How long closing takes, after the hold: no click. */
        const val RELEASE_MS = 40

        /** The level of a frame is that of its loudest stretch of this length: a word that starts late in a frame opens it. */
        const val DETECTOR_WINDOW_MS = 2.5

        /** The threshold's range, as the desktop shows it: -100 dB (always open) to 0 dB. */
        const val MIN_THRESHOLD_DB = -100f
        const val MAX_THRESHOLD_DB = 0f

        /** Where an automatic threshold stays within, whatever the noise. */
        const val AUTO_MIN_THRESHOLD_DB = -70f
        const val AUTO_MAX_THRESHOLD_DB = -26f

        /** How far above the room's noise the automatic threshold is. */
        const val AUTO_MARGIN_DB = 14f

        /** The level of nothing at all. */
        const val SILENCE_DB = -120f

        /** How often the level meter is read: about twenty times a second, as on the desktop. */
        const val METER_INTERVAL_MS = 50

        /** Below this there is no microphone signal at all (muted, stopped): no real microphone is this quiet. */
        private const val NO_SIGNAL_DB = -100f

        /** The noise floor is the quietest moment of this window, in buckets of [FLOOR_BUCKET_MS]. */
        private const val FLOOR_WINDOW_MS = 1600
        private const val FLOOR_BUCKET_MS = 100

        /** The quietest moment is below the noise's average by about this much. */
        private const val FLOOR_BIAS_DB = 2f
        private const val FLOOR_SMOOTHING = 0.35f

        /** What the floor is taken to be before anything was heard. */
        private const val INITIAL_FLOOR_DB = -60f
        private const val FULL_SCALE = 32_768.0
        private const val DEFAULT_THRESHOLD_DB = -50f

        /** A level in dBFS (1.0 is full scale), [SILENCE_DB] for nothing at all. */
        fun toDb(rms: Double): Float = if (rms > 0.0) max(SILENCE_DB, (20.0 * log10(rms)).toFloat()) else SILENCE_DB

        /** The threshold that follows the noise: a margin above it, within bounds. */
        fun autoThresholdDb(noiseFloorDb: Float): Float = (noiseFloorDb + AUTO_MARGIN_DB).coerceIn(AUTO_MIN_THRESHOLD_DB, AUTO_MAX_THRESHOLD_DB)

        fun clampThresholdDb(db: Float): Float = if (db.isFinite()) db.coerceIn(MIN_THRESHOLD_DB, MAX_THRESHOLD_DB) else DEFAULT_THRESHOLD_DB

        private fun readSample(frame: ByteArray, index: Int): Int {
            // Little-endian int16: the low byte is unsigned, the high byte carries the sign.
            val low = frame[index * 2].toInt() and 0xFF
            val high = frame[index * 2 + 1].toInt()
            return high shl 8 or low
        }

        private fun writeSample(frame: ByteArray, index: Int, value: Int) {
            val clamped = value.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            frame[index * 2] = (clamped and 0xFF).toByte()
            frame[index * 2 + 1] = (clamped shr 8).toByte()
        }
    }
}
