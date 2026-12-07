/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.api

import io.element.android.call.api.rtc.MatrixRtcCameraResolution
import io.element.android.call.api.rtc.MatrixRtcMembershipFormat
import io.element.android.call.api.rtc.MatrixRtcPlaybackSource
import io.element.android.call.api.rtc.MatrixRtcPlaybackVolume
import io.element.android.call.api.rtc.MatrixRtcScreenShareOptions
import io.element.android.call.api.rtc.MatrixRtcVideoCodec
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/** The user's in-call preferences, as they stand. */
data class ElementCallPreferences(
    /** Whether received reactions are shown (feature-hq 043 R6). Off, nothing is shown or played. */
    val showsReactions: Boolean,
    /** Whether a shown reaction plays its sound (043 R6). Kept while [showsReactions] is off, so it comes back as left (R7). */
    val playsReactionSounds: Boolean,
    /** How loud every call sound effect plays, 0 to 1 of the call's own level (037 R22). */
    val soundEffectsVolume: Float,
    /** The format the next join uses (043 R13). A call in progress keeps the one it joined with (R14). */
    val membershipFormat: MatrixRtcMembershipFormat,
    /** The codec the next join publishes video with (043 R15, R16a). */
    val videoCodec: MatrixRtcVideoCodec,
    /** How the next screen share is captured: its size, its frame rate and whether the device's audio goes with it. */
    val screenShare: MatrixRtcScreenShareOptions,
    /** How the stage arranges its tiles. Applied at once. */
    val stageLayout: ElementCallStageLayout,
    /**
     * How loud each user's voice and each user's screen share is played here, where that is not as sent. Applied at once,
     * and kept from call to call.
     */
    val playbackVolumes: Map<MatrixRtcPlaybackSource, MatrixRtcPlaybackVolume> = emptyMap(),
    /**
     * InterCom: how long a DM call goes on once the other person has left it. Null where the host has not turned
     * that on (`ElementCallOptions.aloneTimeout`): such a call ends at once, and there is nothing to choose.
     */
    val aloneTimeout: ElementCallAloneTimeout? = null,
    /** Lattice: the size the camera is sent at, from the next join: 720p, or 1080p at up to 6 Mbit/s. */
    val cameraResolution: MatrixRtcCameraResolution = MatrixRtcCameraResolution.DEFAULT,
    /**
     * Lattice: a share has been started from the share sheet on this device, so the share button starts the next one at
     * once with what the sheet kept, as the desktop's does; a long press, or the chevron, opens the sheet.
     */
    val hasChosenScreenShare: Boolean = false,
    /**
     * Lattice: other people's screens are shown, and downloaded, as soon as they share. Off, a share waits for Watch
     * stream; one to one, the other person's screen is shown whatever this says.
     */
    val watchStreamsAutomatically: Boolean = false,
    /**
     * Lattice: voice activity or push to talk, the sensitivity, push to talk's key, delay and sounds, and the phone's noise
     * suppression, echo cancellation and gain control, as the desktop's voice settings. Applied at once to a running call.
     */
    val voiceInput: ElementCallVoiceInput = ElementCallVoiceInput.DEFAULT,
) {
    companion object {
        /**
         * What nobody has changed yet: reactions with their sound, web's sound level, room state so that native callers
         * meet Element Call web callers (043 R13a), and the core's own codec.
         */
        val DEFAULT = ElementCallPreferences(
            showsReactions = true,
            playsReactionSounds = true,
            soundEffectsVolume = 0.5f,
            membershipFormat = MatrixRtcMembershipFormat.ROOM_STATE,
            videoCodec = MatrixRtcVideoCodec.AUTO,
            screenShare = MatrixRtcScreenShareOptions.DEFAULT,
            stageLayout = ElementCallStageLayout.AUTOMATIC,
        )
    }
}

/** InterCom: how long a DM call waits for somebody to come back before it is left for the user. */
enum class ElementCallAloneTimeout(val duration: Duration?) {
    THREE_MINUTES(3.minutes),
    FIVE_MINUTES(5.minutes),
    TEN_MINUTES(10.minutes),

    /** The call is never left for the user: they stay until they hang up. */
    NEVER(null),
    ;

    companion object {
        /** The choice for a time the host states, which is the nearest of these; five minutes for any other. */
        fun of(duration: Duration): ElementCallAloneTimeout = entries.firstOrNull { it.duration == duration } ?: FIVE_MINUTES
    }
}

/** How the stage arranges its tiles. */
enum class ElementCallStageLayout {
    /** The spotlight over a ranked grid, and the small-call layout up to five tiles. */
    AUTOMATIC,

    /** Every tile the same size, shares included and shown whole, filling the stage. Nothing is spotlit. */
    EQUAL_GRID,
}

/**
 * Where the user's in-call preferences are kept: read when the stack is built, written when the user changes one.
 *
 * A port rather than an [ElementCallOptions] member: options are the host's, these are the user's, changed mid-call and
 * expected back next week (037 R14, R15). The default keeps them on the device; a host that wants them in its own
 * settings, or wants to choose the membership format itself (043 R13), implements this.
 */
interface ElementCallPreferencesStore {
    var showsReactions: Boolean

    var playsReactionSounds: Boolean

    /** Clamped to 0..1 by whoever reads it. */
    var soundEffectsVolume: Float

    var membershipFormat: MatrixRtcMembershipFormat

    var videoCodec: MatrixRtcVideoCodec

    var screenShare: MatrixRtcScreenShareOptions

    var stageLayout: ElementCallStageLayout

    /** Only the volumes that are not the default; an implementation that keeps none plays everything as sent. */
    var playbackVolumes: Map<MatrixRtcPlaybackSource, MatrixRtcPlaybackVolume>
        get() = emptyMap()
        set(value) = Unit

    /**
     * InterCom: the user's choice of how long a DM call waits alone, or null while they have made none: then it is
     * the host's `ElementCallOptions.aloneTimeout`. An implementation that keeps nothing always has the host's.
     */
    var aloneTimeout: ElementCallAloneTimeout?
        get() = null
        set(value) = Unit

    /**
     * InterCom: the microphone and deafen as the user left them, which the next call joins with. An implementation
     * that keeps nothing starts every call unmuted and hearing.
     */
    var voiceState: ElementCallVoiceSettings
        get() = ElementCallVoiceSettings()
        set(value) = Unit

    /** Lattice: the size the camera is sent at. An implementation that keeps nothing sends 720p. */
    var cameraResolution: MatrixRtcCameraResolution
        get() = MatrixRtcCameraResolution.DEFAULT
        set(value) = Unit

    /** Lattice: whether a share has been started from the sheet. An implementation that keeps nothing opens the sheet each time. */
    var hasChosenScreenShare: Boolean
        get() = false
        set(value) = Unit

    /** Lattice: whether shares are watched as they start. An implementation that keeps nothing waits for Watch stream. */
    var watchStreamsAutomatically: Boolean
        get() = false
        set(value) = Unit

    /** Lattice: how the microphone is sent. An implementation that keeps nothing has the desktop's defaults: voice activity, automatic. */
    var voiceInput: ElementCallVoiceInput
        get() = ElementCallVoiceInput.DEFAULT
        set(value) = Unit
}

/**
 * InterCom: the user's own microphone and deafen, as one state: deafened is always muted, and remembers what the
 * microphone was before so that undeafening puts it back.
 */
data class ElementCallVoiceSettings(
    val isMicrophoneMuted: Boolean = false,
    val isDeafened: Boolean = false,
    /** While deafened: whether the microphone was muted before, which is what undeafening returns to. */
    val wasMutedBeforeDeafen: Boolean = false,
) {
    /** As read from a store: deafened without muted does not exist. */
    fun normalized(): ElementCallVoiceSettings = when {
        isDeafened && !isMicrophoneMuted -> copy(isMicrophoneMuted = true)
        !isDeafened && wasMutedBeforeDeafen -> copy(wasMutedBeforeDeafen = false)
        else -> this
    }

    /** The microphone button: unmuting while deafened undeafens too. */
    fun withMicrophoneMuted(muted: Boolean): ElementCallVoiceSettings = when {
        muted == isMicrophoneMuted -> this
        muted -> copy(isMicrophoneMuted = true)
        else -> ElementCallVoiceSettings()
    }

    /** The deafen button: on, it mutes; off, the microphone is as it was before. */
    fun withDeafened(deafened: Boolean): ElementCallVoiceSettings = when {
        deafened == isDeafened -> this
        deafened -> ElementCallVoiceSettings(isMicrophoneMuted = true, isDeafened = true, wasMutedBeforeDeafen = isMicrophoneMuted)
        else -> ElementCallVoiceSettings(isMicrophoneMuted = wasMutedBeforeDeafen)
    }
}
