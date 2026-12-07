/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl

import io.element.android.call.api.ElementCallAloneTimeout
import io.element.android.call.api.ElementCallPreferences
import io.element.android.call.api.ElementCallPreferencesStore
import io.element.android.call.api.ElementCallStageLayout
import io.element.android.call.api.ElementCallVoiceInput
import io.element.android.call.api.ElementCallVoiceSettings
import io.element.android.call.api.rtc.MatrixRtcCameraResolution
import io.element.android.call.api.rtc.MatrixRtcMembershipFormat
import io.element.android.call.api.rtc.MatrixRtcPlaybackSource
import io.element.android.call.api.rtc.MatrixRtcPlaybackVolume
import io.element.android.call.api.rtc.MatrixRtcScreenShareOptions
import io.element.android.call.api.rtc.MatrixRtcVideoCodec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import timber.log.Timber
import kotlin.time.Duration

/**
 * The user's preferences as the controller shows them: read from [store], and every change written back to it. A host
 * with its own store may write it behind our back (the sample's Lab writes a scanned code's format), so [reload] reads it
 * again at each join, and the sheets then show what that join used.
 */
internal class StoredElementCallPreferences(
    private val store: ElementCallPreferencesStore,
    /** InterCom: the host's time to wait alone in a DM call, null where it has not turned that on. */
    private val hostAloneTimeout: Duration? = null,
) {
    private val _value = MutableStateFlow(read())

    val value: StateFlow<ElementCallPreferences> = _value.asStateFlow()

    /** Reads the store again, and returns what it now holds. */
    fun reload(): ElementCallPreferences = read().also { _value.value = it }

    private fun read() = ElementCallPreferences(
        showsReactions = store.showsReactions,
        playsReactionSounds = store.playsReactionSounds,
        soundEffectsVolume = store.soundEffectsVolume.coerceIn(0f, 1f),
        membershipFormat = store.membershipFormat,
        videoCodec = store.videoCodec,
        screenShare = store.screenShare.normalized(),
        stageLayout = store.stageLayout,
        playbackVolumes = store.playbackVolumes.mapValues { it.value.normalized() }.filterValues { !it.isDefault },
        aloneTimeout = hostAloneTimeout?.let { store.aloneTimeout ?: ElementCallAloneTimeout.of(it) },
        cameraResolution = store.cameraResolution,
        hasChosenScreenShare = store.hasChosenScreenShare,
        watchStreamsAutomatically = store.watchStreamsAutomatically,
        voiceInput = store.voiceInput.normalized(),
    )

    /** InterCom: nothing where the host has not turned the wait on. */
    fun setAloneTimeout(timeout: ElementCallAloneTimeout) {
        if (hostAloneTimeout == null) return
        Timber.i("ElementCall: alone in a DM call for $timeout")
        store.aloneTimeout = timeout
        _value.update { it.copy(aloneTimeout = timeout) }
    }

    /** InterCom: the microphone and deafen as the user left them, read at each call's start. */
    fun voiceState(): ElementCallVoiceSettings = store.voiceState.normalized()

    fun setVoiceState(state: ElementCallVoiceSettings) {
        Timber.i("ElementCall: microphone ${if (state.isMicrophoneMuted) "muted" else "on"}, ${if (state.isDeafened) "deafened" else "hearing"}, kept")
        store.voiceState = state
    }

    fun setShowsReactions(shows: Boolean) {
        Timber.i("ElementCall: reactions ${if (shows) "shown" else "hidden"}")
        store.showsReactions = shows
        _value.update { it.copy(showsReactions = shows) }
    }

    // Accepted while reactions are hidden: the greyed switch is the screen's business, and a host's own settings may write it.
    fun setPlaysReactionSounds(plays: Boolean) {
        Timber.i("ElementCall: reaction sounds ${if (plays) "on" else "off"}")
        store.playsReactionSounds = plays
        _value.update { it.copy(playsReactionSounds = plays) }
    }

    /** @return the volume as kept, 0 to 1. */
    fun setSoundEffectsVolume(volume: Float): Float {
        val clamped = volume.coerceIn(0f, 1f)
        store.soundEffectsVolume = clamped
        _value.update { it.copy(soundEffectsVolume = clamped) }
        return clamped
    }

    // Not gated on developer mode: a failed MSC join offers Room state to everyone (043 R18a). Read at the next join (R14).
    fun setMembershipFormat(format: MatrixRtcMembershipFormat) {
        Timber.i("ElementCall: membership format $format from the next join")
        store.membershipFormat = format
        _value.update { it.copy(membershipFormat = format) }
    }

    fun setVideoCodec(codec: MatrixRtcVideoCodec) {
        Timber.i("ElementCall: video codec $codec from the next join")
        store.videoCodec = codec
        _value.update { it.copy(videoCodec = codec) }
    }

    fun setScreenShareOptions(options: MatrixRtcScreenShareOptions) {
        val normalized = options.normalized()
        Timber.i("ElementCall: screen shares $normalized from the next share")
        store.screenShare = normalized
        _value.update { it.copy(screenShare = normalized) }
    }

    /** Lattice: the share button starts at once from now on, or opens the sheet again. */
    fun setScreenShareChosen(chosen: Boolean) {
        store.hasChosenScreenShare = chosen
        _value.update { it.copy(hasChosenScreenShare = chosen) }
    }

    /** Lattice: turned on, the shares running that were not stopped by hand are watched at once; off changes nothing running. */
    fun setWatchStreamsAutomatically(automatic: Boolean) {
        Timber.i("ElementCall: watch streams automatically $automatic")
        store.watchStreamsAutomatically = automatic
        _value.update { it.copy(watchStreamsAutomatically = automatic) }
    }

    /** Lattice: read at the next join, as the codec is. */
    fun setCameraResolution(resolution: MatrixRtcCameraResolution) {
        Timber.i("ElementCall: camera at $resolution from the next join")
        store.cameraResolution = resolution
        _value.update { it.copy(cameraResolution = resolution) }
    }

    /** Lattice: within its ranges, kept, and shown. @return it as kept. */
    fun setVoiceInput(input: ElementCallVoiceInput): ElementCallVoiceInput {
        val normalized = input.normalized()
        // Not logged per step: the sensitivity's slider says this as it is let go, the release delay's too.
        if (normalized == _value.value.voiceInput) return normalized
        Timber.i("ElementCall: voice input $normalized")
        store.voiceInput = normalized
        _value.update { it.copy(voiceInput = normalized) }
        return normalized
    }

    fun setStageLayout(layout: ElementCallStageLayout) {
        Timber.i("ElementCall: stage layout $layout")
        store.stageLayout = layout
        _value.update { it.copy(stageLayout = layout) }
    }

    /**
     * Kept for [source] from here on, or forgotten when it is the default.
     *
     * @return every volume now kept, for whoever is playing.
     */
    fun setPlaybackVolume(source: MatrixRtcPlaybackSource, volume: MatrixRtcPlaybackVolume): Map<MatrixRtcPlaybackSource, MatrixRtcPlaybackVolume> {
        val normalized = volume.normalized()
        val volumes = _value.value.playbackVolumes.let { if (normalized.isDefault) it - source else it + (source to normalized) }
        // Not logged per step: a slider being dragged says this many times a second.
        store.playbackVolumes = volumes
        _value.update { it.copy(playbackVolumes = volumes) }
        return volumes
    }
}
