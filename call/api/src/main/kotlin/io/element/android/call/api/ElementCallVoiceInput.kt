/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.api

/**
 * Lattice: how the microphone is sent, as the desktop's voice settings have it (the call's Audio settings and Settings →
 * Voice & Video), with the desktop's defaults and ranges. Applied at once to a running call, and kept for the next ones.
 */
data class ElementCallVoiceInput(
    val mode: ElementCallInputMode = ElementCallInputMode.VOICE_ACTIVITY,
    /** Voice activity: the threshold follows the room's noise, 14 dB above it, within -70 to -26 dB. */
    val isSensitivityAutomatic: Boolean = true,
    /** Voice activity: the level the microphone opens at where it is set by hand, in dBFS, [MIN_SENSITIVITY_DB] to [MAX_SENSITIVITY_DB]. */
    val sensitivityDb: Int = DEFAULT_SENSITIVITY_DB,
    /** Push to talk: the hardware key held to talk while the call screen is in front; none at first, as on the desktop. */
    val pushToTalkKey: ElementCallPushToTalkKey = ElementCallPushToTalkKey.NONE,
    /** Push to talk: how long the microphone stays open once let go, in ms, 0 to [MAX_RELEASE_DELAY_MS]. */
    val pushToTalkReleaseDelayMs: Int = DEFAULT_RELEASE_DELAY_MS,
    /** Push to talk: a short sound when the microphone opens and closes. */
    val playsPushToTalkSounds: Boolean = true,
    val noiseSuppression: ElementCallNoiseSuppression = ElementCallNoiseSuppression.STANDARD,
    /** The phone's echo cancellation, a developer option as on the desktop. */
    val isEchoCancellationEnabled: Boolean = true,
    /** The phone's automatic gain control, a developer option as on the desktop. */
    val isAutoGainControlEnabled: Boolean = true,
) {
    /** Within the ranges, as read from a store that may hold anything. */
    fun normalized(): ElementCallVoiceInput = copy(
        sensitivityDb = sensitivityDb.coerceIn(MIN_SENSITIVITY_DB, MAX_SENSITIVITY_DB),
        pushToTalkReleaseDelayMs = pushToTalkReleaseDelayMs.coerceIn(0, MAX_RELEASE_DELAY_MS),
    )

    val isPushToTalk: Boolean get() = mode == ElementCallInputMode.PUSH_TO_TALK

    companion object {
        /** The threshold's range, as the desktop shows it: -100 dB (always open) to 0 dB. */
        const val MIN_SENSITIVITY_DB = -100
        const val MAX_SENSITIVITY_DB = 0
        const val DEFAULT_SENSITIVITY_DB = -50

        /** The release delay Lattice starts with: the end of the last word is not cut off. */
        const val DEFAULT_RELEASE_DELAY_MS = 200
        const val MAX_RELEASE_DELAY_MS = 1000

        /** The release delay's slider moves in steps of this, as the desktop's. */
        const val RELEASE_DELAY_STEP_MS = 10

        val DEFAULT = ElementCallVoiceInput()
    }
}

/** Lattice: how the microphone is sent. */
enum class ElementCallInputMode {
    /** The microphone opens by itself while you speak (the default). */
    VOICE_ACTIVITY,

    /** The microphone opens while a button or key is held. */
    PUSH_TO_TALK,
}

/**
 * Lattice: the hardware key push to talk is held with, while the call screen is in front. Only there: the volume keys are
 * the phone's everywhere else, and the other one keeps changing the volume in the call.
 */
enum class ElementCallPushToTalkKey {
    NONE,
    VOLUME_UP,
    VOLUME_DOWN,
}

/**
 * Lattice: how much noise is taken out of the microphone. The desktop's *Standard* is the browser's own suppression; here it is
 * the phone's own, which its voice-call input runs. The desktop's *Strong* (RNNoise) is not offered on Android, as the desktop
 * does not offer it where it cannot run.
 */
enum class ElementCallNoiseSuppression {
    OFF,
    STANDARD,
}

/** Lattice: where a press of push to talk comes from. Each is held and let go on its own; the microphone is open while any is held. */
enum class ElementCallPushToTalkSource {
    /** The hold-to-talk button on the call screen. */
    BUTTON,

    /** The hardware key of [ElementCallVoiceInput.pushToTalkKey]. */
    KEY,
}
