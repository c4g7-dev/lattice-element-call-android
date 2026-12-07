/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.voice

import io.element.android.call.api.ElementCallPushToTalkSource
import io.element.android.call.api.ElementCallVoiceInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Lattice: push to talk, as the desktop's (`element-call/src/voice/pushToTalk.ts`): transmitting while held, and for the release
 * delay after the last source was let go. A press within the delay carries on without a gap. Each source (the call screen's
 * button, the volume key) is held and let go on its own.
 *
 * Not thread safe: called on the controller's scope, which the release timer runs on too.
 */
internal class PushToTalk(
    private val scope: CoroutineScope,
    /** Read at each release, so that a change applies at once. */
    private val releaseDelayMs: () -> Int,
) {
    private val held = mutableSetOf<ElementCallPushToTalkSource>()
    private var releaseJob: Job? = null
    private val _isTransmitting = MutableStateFlow(false)

    /** Whether it is held, or was let go less than the release delay ago. */
    val isTransmitting: StateFlow<Boolean> = _isTransmitting.asStateFlow()

    /** Whether [source] holds it right now; any source when null. */
    fun isHeld(source: ElementCallPushToTalkSource? = null): Boolean = if (source == null) held.isNotEmpty() else source in held

    fun press(source: ElementCallPushToTalkSource) {
        held += source
        cancelRelease()
        _isTransmitting.value = true
    }

    fun release(source: ElementCallPushToTalkSource) {
        if (!held.remove(source) || held.isNotEmpty()) return
        val delayMs = releaseDelayMs().coerceIn(0, ElementCallVoiceInput.MAX_RELEASE_DELAY_MS)
        cancelRelease()
        if (delayMs == 0) {
            _isTransmitting.value = false
            return
        }
        releaseJob = scope.launch {
            delay(delayMs.toLong())
            releaseJob = null
            if (held.isEmpty()) _isTransmitting.value = false
        }
    }

    /**
     * Lets go of every source, with the release delay: the call screen has lost the window (another app, the floating
     * window, the screen off), and hears no key-up or lifted finger any more. The desktop's `releaseWindowKeys`.
     */
    fun releaseAll() {
        held.toList().forEach(::release)
    }

    /** Stops transmitting at once, with nothing held: another input mode, the end of the call. */
    fun reset() {
        cancelRelease()
        held.clear()
        _isTransmitting.value = false
    }

    private fun cancelRelease() {
        releaseJob?.cancel()
        releaseJob = null
    }
}
