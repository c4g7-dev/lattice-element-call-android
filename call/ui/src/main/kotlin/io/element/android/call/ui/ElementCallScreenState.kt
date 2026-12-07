/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.ui

import io.element.android.call.api.ElementCallAloneTimeout
import io.element.android.call.api.ElementCallConnection
import io.element.android.call.api.ElementCallConnectionStats
import io.element.android.call.api.ElementCallHandRequestFailure
import io.element.android.call.api.ElementCallInterruption
import io.element.android.call.api.ElementCallStageLayout
import io.element.android.call.api.ElementCallVoiceInput
import io.element.android.call.api.audio.CallAudioDevice
import io.element.android.call.api.rtc.MatrixRtcAudioLevel
import io.element.android.call.api.rtc.MatrixRtcCameraResolution
import io.element.android.call.api.rtc.MatrixRtcFrameEncryptionState
import io.element.android.call.api.rtc.MatrixRtcMembershipFormat
import io.element.android.call.api.rtc.MatrixRtcPlaybackSource
import io.element.android.call.api.rtc.MatrixRtcPlaybackVolume
import io.element.android.call.api.rtc.MatrixRtcReactionKind
import io.element.android.call.api.rtc.MatrixRtcReceiveStats
import io.element.android.call.api.rtc.MatrixRtcScreenShareOptions
import io.element.android.call.api.rtc.MatrixRtcStreamRef
import io.element.android.call.api.rtc.MatrixRtcVideoCodec
import io.element.android.call.api.rtc.MatrixRtcVideoFrame
import io.element.android.call.api.rtc.MatrixRtcVoiceMeter
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.Flow

/**
 * InterCom: the camera as its button shows it. On and off are the user's; the other two are why it cannot be turned
 * on, drawn as the camera with a small no-entry badge, as the desktop app draws a device that is not there.
 */
enum class ElementCallCameraState {
    ON,
    OFF,

    /** The permission was refused: a tap asks again where Android still asks, and leads to the settings where it does not. */
    BLOCKED,

    /** The device has no camera: the button says so and does nothing. */
    NO_DEVICE,
    ;

    companion object {
        fun of(hasCamera: Boolean, isPermissionRefused: Boolean, isPermissionGranted: Boolean, isEnabled: Boolean) = when {
            !hasCamera -> NO_DEVICE
            isEnabled -> ON
            isPermissionRefused && !isPermissionGranted -> BLOCKED
            else -> OFF
        }
    }
}

/**
 * Lattice: the microphone as its buttons show it, in the camera's four states. On and muted are the user's; blocked and no
 * device are why it cannot be heard, drawn as the microphone with the no-entry badge, as the desktop draws them. The call
 * runs in all four.
 */
enum class ElementCallMicrophoneState {
    ON,
    MUTED,

    /** The permission was refused: a tap asks again where Android still asks, and leads to the settings where it does not. */
    BLOCKED,

    /** The device has no microphone: the button says so and does nothing. */
    NO_DEVICE,
    ;

    /** Whether the microphone is not heard, muted or not there to be. */
    val isSilent: Boolean get() = this != ON

    /** Whether it cannot be used, which the badge shows. */
    val isUnavailable: Boolean get() = this == BLOCKED || this == NO_DEVICE

    companion object {
        fun of(hasMicrophone: Boolean, isPermissionRefused: Boolean, isPermissionGranted: Boolean, isMuted: Boolean) = when {
            !hasMicrophone -> NO_DEVICE
            isPermissionRefused && !isPermissionGranted -> BLOCKED
            isMuted -> MUTED
            else -> ON
        }
    }
}

data class ElementCallScreenState(
    val connection: ElementCallConnection,
    /** A voice call rather than a video one, as the user asked for it: the icon beside "Calling…" (030 R14). */
    val isAudioCall: Boolean,
    /**
     * Members the RTC core sees in the slot, including us. Known before media connects, and in every
     * compatibility mode - the core is fed a membership in all three.
     *
     * Zero until the first snapshot arrives, which on a call we have joined is a passing state rather
     * than a claim that the call is empty.
     */
    val memberCount: Int,
    /** Meter readings by member id, ours included: what we capture and what we decode. */
    val audioLevels: ImmutableMap<String, MatrixRtcAudioLevel>,
    /**
     * RTP receive counters by remote stream - each composed tile's, and its member's microphone.
     * Empty until the transport's first report, so a stream missing here is not yet known rather than
     * receiving nothing.
     */
    val receiveStats: ImmutableMap<MatrixRtcStreamRef, MatrixRtcReceiveStats>,
    /**
     * Last per-member frame-encryption state the core has reported.
     *
     * A member absent from this map is one the core has said nothing about since we connected, which is
     * not the same as one it reports as fine - and says nothing at all about the wire, which the transport
     * encrypts to the SFU either way. This is only about media being *also* encrypted end to end.
     */
    val frameEncryption: ImmutableMap<String, MatrixRtcFrameEncryptionState>,
    val isMicrophoneMuted: Boolean,
    /** Lattice: what the microphone button shows and does, see [ElementCallMicrophoneState]. */
    val microphoneState: ElementCallMicrophoneState,
    /** InterCom: deafened, nothing of the call is played and the microphone is muted. */
    val isDeafened: Boolean,
    /** Whether we are publishing a test tone instead of the microphone. */
    val isAudioTestToneEnabled: Boolean,
    /** Everywhere call audio could come out of, best candidate first. Updates as devices come and go. */
    val audioDevices: ImmutableList<CallAudioDevice>,
    /** Where call audio is going, or null before a route has been taken. */
    val selectedAudioDevice: CallAudioDevice?,
    val isMicrophonePermissionGranted: Boolean,
    /** Whether our camera is capturing and publishing. */
    val isCameraEnabled: Boolean,
    /** Whether the camera in use faces the user, which is what decides if the self view mirrors. */
    val isFrontCamera: Boolean,
    /** Whether there is another camera to switch to; without, our tile has no switch button (019 R24). */
    val isCameraSwitchAvailable: Boolean,
    /**
     * Whether the camera permission has been granted. False also covers "never asked" - the camera is
     * only requested when the user reaches for it, so the two are the same thing as far as the screen
     * is concerned: tapping the button is what resolves either.
     */
    val isCameraPermissionGranted: Boolean,
    /** InterCom: what the camera button shows and does, see [ElementCallCameraState]. */
    val cameraState: ElementCallCameraState,
    /** InterCom: when the call is left for being alone in it, on the elapsed-realtime clock; null while somebody else is here. */
    val aloneDeadlineElapsedMs: Long?,
    /** Whether the host has turned screen sharing on. False, and the bar has no share button at all. */
    val isScreenShareAvailable: Boolean,
    /**
     * Whether we are sharing our screen.
     *
     * Can turn itself off: the user can end a share from the system's cast notification, without the
     * app being involved, so the button has to follow this rather than its own memory of the last tap.
     */
    val isScreenSharing: Boolean,
    /** Off while our own media server reconnects, as a share could not start; stopping one never is (034 R15). */
    val isScreenShareStartEnabled: Boolean,
    /**
     * Lattice: a share has been started from the sheet before, so the share button starts the next one at once with what
     * the sheet kept; a long press, or the More sheet's chevron, opens the sheet.
     */
    val sharesScreenAtOnce: Boolean,
    /** Lattice: what the server's budget would hold the next share to, in bit/s, for the sheet's line; null where it would not. */
    val screenShareServerLimitBps: Long?,
    /** Whether tiles are showing their debug readout, toggled from the Preferences sheet in developer mode. */
    val isTileStatsVisible: Boolean,
    /**
     * Video by [CallTileData.tileId], for the tiles that have video - ourselves included. Empty
     * before media connects, and a tile absent from it has no video to show.
     *
     * Flows rather than the latest frames, which is the unusual part of this state class and is
     * deliberate: a frame held in state would recompose the whole screen thirty times a second. Each
     * flow is a stable reference for as long as that member is in the call, and only their tile
     * collects it - which is also what decides whether their video is decoded at all.
     */
    val videoFrames: ImmutableMap<String, Flow<MatrixRtcVideoFrame>>,
    /** The room's display name, or null until it has been read. */
    val roomName: String?,
    /** Whether the room is a DM. False until the room has been read. Decides whether the duration is shown over the stage. */
    val isDm: Boolean,
    /** When media first connected, on the elapsed-realtime clock, or null while connecting. */
    val connectedAtElapsedMs: Long?,
    /**
     * What is drawn, in the order it is drawn: our own tile first, then the core's ranking, joined with
     * the room so they have names and faces. A member sharing their screen is two of them.
     */
    val tiles: ImmutableList<CallTileData>,
    /**
     * What the spotlight shows: a hero, or in a large call with no hero the speaker, or nothing.
     * The layout's choice, never the head of the ranking (spec 003 R3). See [CallSpotlight].
     */
    val spotlight: CallSpotlight.Choice,
    /**
     * The [CallTileData.tileId] filling the stage, or null. Purely local (spec 000 R3): it survives
     * rotation and ends when the tile leaves or the call is minimised (000 R10, R19, R25).
     */
    val fullscreenTileId: String?,
    /** Whether the fullscreen HUD is shown: hidden on entry, toggled by a single tap (000 R8, R9). */
    val isFullscreenChromeVisible: Boolean,
    /**
     * Lattice: the [CallTileData.tileId] shown large with the others in a strip, as a click does on the desktop; null when
     * none is. Purely local, like fullscreen: it ends when the tile leaves or the call gets too small to need it. While a
     * tile is focused, [tiles] carries no hero and [spotlight] no choice: the focused tile is the one in the spotlight.
     */
    val focusedTileId: String?,
    /**
     * Whether the stage's chrome is shown: in landscape the top bar and the control bar, in portrait
     * the control bar alone (spec 014 R1, R30). Always true until there is a stage to look at (R13).
     */
    val isStageChromeVisible: Boolean,
    /** The corner our floating tile is in (019 R18, R20). */
    val ownTileCorner: ElementCallOwnTileCorner,
    /** Whether our hand is up, as our tile shows it: the core shows a request at once and retries it until it lands. */
    val isHandRaised: Boolean,
    /** What the bar offers beyond its four, in the More sheet's order: the hand (009 R2, R33), reactions (R33), screen share. */
    val extraActions: ImmutableList<ElementCallBarAction>,
    /** The bar's More sheet or the reaction picker. Closed on rotation, backgrounding, minimising and the call ending (009 R27). */
    val presentedSheet: ElementCallSheet?,
    /** The reactions the picker offers, the core's set in its order (009 R11); empty while it is closed. */
    val reactionCatalogue: ImmutableList<MatrixRtcReactionKind>,
    /** Off while our homeserver is unreachable: a reaction could not reach anyone (034 R15). */
    val isReactionControlEnabled: Boolean,
    /** The service interruptions list, held until a cause has lasted a moment (034 R13, R35). */
    val interruptions: ImmutableList<ElementCallInterruption>,
    /** Lattice: how the connection is, for the card behind the signal bars; null before anything was measured. */
    val connectionStats: ElementCallConnectionStats?,
    /** Lattice: what the signal bars in the top bar show; null where they are not shown, before the call is connected. */
    val signalLevel: CallSignalLevel?,
    /** Off while our homeserver is unreachable: a raise could not reach anyone (034 R15). */
    val isRaiseHandEnabled: Boolean,
    /** A raise or lower that failed, to tell the user about (009 R22). */
    val handRequestFailure: ElementCallHandRequestFailure?,
    /**
     * The [CallTileData.tileId] picture-in-picture would show, or null when it shows no tile of ours
     * (alone in the call). The tile drawing it reports where it is, so the window grows out of it.
     */
    val pictureInPictureTileId: String?,
    /**
     * The system is about to shrink the screen into the floating window without waiting: the chrome and our own
     * floating tile are hidden at once, so what shrinks is the call rather than its controls.
     */
    val isLeavingForPictureInPicture: Boolean,
    /**
     * What the overflow menu shows: the library version and the core it was built against. Carried in
     * state rather than read from `ElementCallVersion` where they are drawn, so previews and screenshots
     * show a fixed value rather than one that changes with every release.
     */
    val libraryVersion: String,
    val coreVersion: String,
    /**
     * Each received reaction as it should appear, for the overlay to collect itself: a list here would recompose the
     * whole screen, stage included, with every one (feature-hq 037 R5). Stable for the screen's life.
     */
    val reactions: Flow<ElementCallReactionBubbleData>,
    /**
     * The settings sheet that is up, if any: saved across rotation, gone with the screen in PiP or minimised (037 R12a,
     * 043 R5). Drawn only while [isSettingsSheetDrawn].
     */
    val settingsSheet: ElementCallSettingsSheet?,
    /** Received reactions are shown (043 R6). */
    val showsReactions: Boolean,
    /** Shown reactions play their sound (043 R6); kept, and greyed, while [showsReactions] is off (R7). */
    val playsReactionSounds: Boolean,
    val soundEffectsVolume: Float,
    /** The format the next join uses (043 R11, R14). */
    val membershipFormat: MatrixRtcMembershipFormat,
    /** The codec the next join publishes with (043 R15, R16a). */
    val videoCodec: MatrixRtcVideoCodec,
    /** How the next screen share is captured, as the share sheet shows it. */
    val screenShare: MatrixRtcScreenShareOptions,
    /** How the stage arranges its tiles. */
    val stageLayout: ElementCallStageLayout,
    /** InterCom: how long a DM call waits alone, for the Preferences sheet; null where the host has not turned that on. */
    val aloneTimeout: ElementCallAloneTimeout?,
    /** Lattice: the size the camera is sent at from the next join, for the Preferences sheet. */
    val cameraResolution: MatrixRtcCameraResolution,
    /** How loud each user's voice and share is played here, where that is not as sent. */
    val playbackVolumes: ImmutableMap<MatrixRtcPlaybackSource, MatrixRtcPlaybackVolume>,
    /** The tile whose volume sheet is open, see [ElementCallScreenEvent.ShowTileVolume]; null when none is. */
    val volumeTile: CallTileData?,
    /** What the codec choice offers, Auto first (043 R15); empty while Developer options is closed. */
    val videoCodecs: ImmutableList<MatrixRtcVideoCodec>,
    /** The format this call joined with, which a failure is judged by (043 R18). */
    val joiningFormat: MatrixRtcMembershipFormat?,
    /** Whether the settings menu offers Developer options (043 R4). */
    val isDeveloperModeEnabled: Boolean,
    /** Lattice: who sees our own screen share, for the eye and count in the sharing banner; empty while we do not share. */
    val ownShareViewers: ImmutableList<CallShareViewer>,
    /** Lattice: the list behind a share's eye, while it is open: who sees that share. Null while it is closed. */
    val shownShareViewers: ImmutableList<CallShareViewer>?,
    /** Lattice: other people's shares are watched as they start, for the Preferences sheet. */
    val watchStreamsAutomatically: Boolean,
    /** Lattice: voice activity or push to talk and the rest of the voice settings, for the Preferences sheet and the controls. */
    val voiceInput: ElementCallVoiceInput,
    /** Lattice: push to talk is held, or in its release delay, and the microphone heard: the hold-to-talk button shows it. */
    val isPushToTalkTransmitting: Boolean,
    /**
     * Lattice: the microphone as the voice gate hears it, for the meter of the Preferences sheet to collect itself while it is
     * shown: twenty readings a second here would recompose the whole screen with each. Stable for the screen's life.
     */
    val voiceMeter: Flow<MatrixRtcVoiceMeter?>,
    val eventSink: (ElementCallScreenEvent) -> Unit,
) {
    val spotlightTileId: String? get() = focusedTileId ?: spotlight.tileId

    /** How loud [tile] is played here: its user's voice, or their share's audio. */
    fun playbackVolume(tile: CallTileData): MatrixRtcPlaybackVolume = playbackVolumes[tile.playbackSource] ?: MatrixRtcPlaybackVolume.DEFAULT

    /** Every tile the same size and nothing spotlit: [tiles] then carries no hero and [spotlight] no choice. */
    val isEqualGrid: Boolean get() = stageLayout == ElementCallStageLayout.EQUAL_GRID

    /**
     * Whether [settingsSheet] is drawn. Not over a failed call, whose screen is the whole screen, Use Room state included
     * (043 R18a). The spec is silent here: open-questions Q3. Flip this line to leave the sheet up instead.
     */
    val isSettingsSheetDrawn: Boolean get() = connection !is ElementCallConnection.Failed

    val showsRaiseHandControl: Boolean get() = ElementCallBarAction.RAISED_HAND in extraActions

    /** Lattice: the hold-to-talk button is on the controls in push to talk. */
    val showsPushToTalkButton: Boolean get() = voiceInput.isPushToTalk

    val barSlot: ElementCallBarSlot? get() = extraActions.toBarSlot()

    /** The way down in one tap, since the control that raised it may be behind More (009 R2, R17). Under a sheet, hidden. */
    val showsRaisedHandBanner: Boolean get() = isHandRaised && showsRaiseHandControl && presentedSheet == null

    val fullscreenTile: CallTileData?
        get() = fullscreenTileId?.let { id -> tiles.firstOrNull { it.tileId == id } }

    /** The tile in the spotlight. Never ourselves (spec 003 R2). */
    val spotlightTile: CallTileData?
        get() = spotlightTileId?.let { id -> tiles.firstOrNull { it.tileId == id } }

    /** Every remote hero, in the model's order: the spotlight's stack (spec 003 R19, R20). */
    val heroes: ImmutableList<String>
        get() = tiles.filter { it.isHero && !it.isLocal }.map { it.tileId }.toImmutableList()

    /**
     * What the grid places, in order: our own tile first, then the model's order with every hero
     * and the spotlit tile removed (spec 003 R1, R17). The UI never re-sorts.
     */
    val gridTiles: ImmutableList<CallTileData>
        get() = tiles.filterNot { it.isHero || it.tileId == spotlightTileId }.toImmutableList()
}
