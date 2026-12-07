/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.rtc.media

import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AudioEffect
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import io.element.android.call.api.rtc.MatrixRtcInputProcessing
import io.element.android.call.impl.util.runCatchingExceptions
import timber.log.Timber

/**
 * Lattice: the phone's own noise suppression, echo cancellation and gain control on one capture, each switched on or off.
 *
 * The microphone is captured as `VOICE_COMMUNICATION`, which runs the phone's voice-call input: what each phone does there is
 * its own (often several microphones, tuned by its maker), and the core's WebRTC does none of it, being handed frames already
 * captured. The three are the platform's effects on that capture, where the phone offers them as such; a phone that does one
 * inside its input with no effect to switch keeps it, and the log says which could not be switched.
 */
internal class InputEffects(private val audioSessionId: Int) {
    private val lock = Any()
    private var noiseSuppressor: AudioEffect? = null
    private var echoCanceler: AudioEffect? = null
    private var gainControl: AudioEffect? = null
    private var isReleased = false

    /** Switches each effect as [processing] says, creating it the first time. */
    fun switchTo(processing: MatrixRtcInputProcessing) = synchronized(lock) {
        if (isReleased) return@synchronized
        noiseSuppressor = switch(noiseSuppressor, processing.noiseSuppression, "noise suppression") {
            if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(audioSessionId) else null
        }
        echoCanceler = switch(echoCanceler, processing.echoCancellation, "echo cancellation") {
            if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(audioSessionId) else null
        }
        gainControl = switch(gainControl, processing.autoGainControl, "gain control") {
            if (AutomaticGainControl.isAvailable()) AutomaticGainControl.create(audioSessionId) else null
        }
    }

    fun release() = synchronized(lock) {
        isReleased = true
        listOfNotNull(noiseSuppressor, echoCanceler, gainControl).forEach { runCatchingExceptions { it.release() } }
        noiseSuppressor = null
        echoCanceler = null
        gainControl = null
    }

    private fun switch(effect: AudioEffect?, enabled: Boolean, name: String, create: () -> AudioEffect?): AudioEffect? {
        val current = effect ?: runCatchingExceptions { create() }
            .onFailure { Timber.w(it, "MatrixRTC: the phone's $name could not be reached") }
            .getOrNull()
        if (current == null) {
            Timber.i("MatrixRTC: the phone offers no $name to switch ${onOff(enabled)}")
            return null
        }
        if (current.enabled != enabled) {
            runCatchingExceptions { current.setEnabled(enabled) }
                .onSuccess { status ->
                    if (status != AudioEffect.SUCCESS) Timber.w("MatrixRTC: the phone's $name refused to turn ${onOff(enabled)} ($status)")
                }
                .onFailure { Timber.w(it, "MatrixRTC: the phone's $name could not be switched") }
        }
        Timber.i("MatrixRTC: the phone's $name ${onOff(current.enabled)}")
        return current
    }

    private fun onOff(enabled: Boolean) = if (enabled) "on" else "off"
}
