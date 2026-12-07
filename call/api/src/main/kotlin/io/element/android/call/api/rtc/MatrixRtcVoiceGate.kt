/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.api.rtc

/**
 * Lattice: what decides, one captured frame at a time, whether the microphone is sent or digital silence is, as the desktop's
 * gate does. See [MatrixRtcMediaSession.setVoiceGate].
 */
data class MatrixRtcVoiceGate(
    /** Push to talk: open exactly while [isTransmitting]. Otherwise voice activity: open while the level reaches the threshold. */
    val isPushToTalk: Boolean = false,
    /** Voice activity: the threshold follows the room's noise rather than [thresholdDb]. */
    val isThresholdAutomatic: Boolean = true,
    /** Voice activity: the threshold set by hand, in dBFS. */
    val thresholdDb: Float = -50f,
    /** Push to talk: whether it is held (its release delay included), the microphone on and the user not deafened. */
    val isTransmitting: Boolean = false,
) {
    companion object {
        /** Voice activity with the threshold that follows the noise: the desktop's default. */
        val DEFAULT = MatrixRtcVoiceGate()
    }
}

/**
 * Lattice: the phone's own processing of the microphone, on the capture itself. Each where the phone lets it be turned on and
 * off; a phone that runs one inside its voice-call input and offers no switch for it keeps it whatever this says.
 */
data class MatrixRtcInputProcessing(
    val noiseSuppression: Boolean = true,
    val echoCancellation: Boolean = true,
    val autoGainControl: Boolean = true,
) {
    companion object {
        val DEFAULT = MatrixRtcInputProcessing()
    }
}

/**
 * Lattice: the microphone as the gate hears it, about twenty times a second: for a level meter with the threshold on it.
 */
data class MatrixRtcVoiceMeter(
    /** The loudest moment since the last reading, in dBFS: -120 for nothing at all. */
    val levelDb: Float,
    /** Whether the voice went through at any time since the last reading. */
    val isOpen: Boolean,
    /** The threshold in force, in dBFS: the one set by hand, or the one that follows the noise. */
    val thresholdDb: Float,
    /** The room's noise as the automatic threshold sees it, in dBFS. */
    val noiseFloorDb: Float,
)
