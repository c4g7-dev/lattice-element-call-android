/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.ui

import io.element.android.call.api.ElementCallAloneTimeout
import io.element.android.call.api.ElementCallInputMode
import io.element.android.call.api.ElementCallNoiseSuppression
import io.element.android.call.api.ElementCallPushToTalkKey
import io.element.android.call.api.rtc.MatrixRtcCameraResolution
import io.element.android.call.api.rtc.MatrixRtcMembershipFormat
import io.element.android.call.api.rtc.MatrixRtcScreenSharePreset
import io.element.android.call.api.rtc.MatrixRtcVideoCodec

/**
 * Semantics test tags on the composables a UI test has to reach by hand rather than by label: the
 * things with no text and no content description, because they are pictures.
 */
object ElementCallTestTags {
    /** One tile in the call screen's layout, by its [CallTileData.tileId]. */
    fun tile(tileId: String): String = "element_call_tile_$tileId"

    /** The hero stack's arrows, in landscape, and its "1 of n" position pill. */
    const val HERO_PREVIOUS = "element_call_hero_previous"
    const val HERO_NEXT = "element_call_hero_next"
    const val HERO_INDICATOR = "element_call_hero_indicator"

    /** The fullscreen HUD's close button, which leaves fullscreen and is not the minimise button (spec 000 R12). */
    const val EXIT_FULLSCREEN = "element_call_exit_fullscreen"

    /** The top bar's settings button, which opens the settings menu (feature-hq 043 R1). */
    const val SETTINGS = "element_call_settings"

    /** InterCom: the microphone and the deafen buttons of the control bar. */
    const val MICROPHONE = "element_call_microphone"
    const val DEAFEN = "element_call_deafen"

    /** InterCom: the camera button, and the notice of being alone in a DM call with its two buttons. */
    const val CAMERA = "element_call_camera"
    const val ALONE_BANNER = "element_call_alone_banner"
    const val ALONE_STAY = "element_call_alone_stay"
    const val ALONE_LEAVE = "element_call_alone_leave"

    /** InterCom: one choice of how long a DM call waits alone, in the Preferences sheet. */
    fun preferencesAloneTimeout(timeout: ElementCallAloneTimeout): String = "element_call_preferences_alone_${timeout.name.lowercase()}"

    /** Lattice: one choice of the camera's size in the Preferences sheet. */
    fun preferencesCameraResolution(resolution: MatrixRtcCameraResolution): String = "element_call_preferences_camera_${resolution.name.lowercase()}"

    /** Lattice: the minimised bar's microphone. */
    const val MINIMIZED_MICROPHONE = "element_call_minimized_microphone"

    /** Lattice: one of the share sheet's presets. */
    fun screenSharePreset(preset: MatrixRtcScreenSharePreset): String = "element_call_screen_share_preset_${preset.name.lowercase()}"

    /** Lattice: the share sheet's line saying what the server's budget holds the share to. */
    const val SCREEN_SHARE_SERVER_LIMIT = "element_call_screen_share_server_limit"

    /** Lattice: the More sheet's way into the share sheet, beside the share row, once the row shares at once. */
    const val SCREEN_SHARE_OPTIONS = "element_call_screen_share_options"

    /** The settings menu's Preferences item and the sheet it opens (feature-hq 037, 043), named as iOS names them. */
    const val PREFERENCES = "element_call_preferences"
    const val PREFERENCES_SHEET = "element_call_preferences_sheet"
    const val PREFERENCES_SHOW_REACTIONS = "element_call_preferences_show_reactions"
    const val PREFERENCES_PLAY_REACTION_SOUNDS = "element_call_preferences_play_reaction_sounds"
    const val PREFERENCES_SOUND_EFFECTS_VOLUME = "element_call_preferences_sound_effects_volume"
    const val PREFERENCES_VERSION = "element_call_preferences_version"

    /** The settings menu's Developer options item and the sheet it opens, in developer mode only (043 R3, R4). */
    const val DEVELOPER_OPTIONS = "element_call_developer_options"
    const val DEVELOPER_OPTIONS_SHEET = "element_call_developer_options_sheet"
    const val DEVELOPER_OPTIONS_TILE_STATS = "element_call_developer_options_tile_stats"

    /** One membership format's row (043 R11). */
    fun developerOptionsMembershipFormat(format: MatrixRtcMembershipFormat): String =
        "element_call_developer_options_membership_format_${format.name.lowercase()}"

    /** One video codec's row, Auto included (043 R15). */
    fun developerOptionsVideoCodec(codec: MatrixRtcVideoCodec): String = "element_call_developer_options_video_codec_${codec.name.lowercase()}"

    const val SCREEN_SHARE_SHEET = "element_call_screen_share_sheet"
    const val SCREEN_SHARE_AUDIO = "element_call_screen_share_audio"
    const val SCREEN_SHARE_START = "element_call_screen_share_start"

    /** Lattice: Edit stream's line that viewers keep watching, and its button that stops the running share. */
    const val SCREEN_SHARE_EDIT_HINT = "element_call_screen_share_edit_hint"
    const val SCREEN_SHARE_STOP = "element_call_screen_share_stop"

    /** Lattice: the banner's button that opens Edit stream. */
    const val SCREEN_SHARE_EDIT = "element_call_screen_share_edit"

    fun screenShareMaxEdge(maxEdge: Int): String = "element_call_screen_share_max_edge_$maxEdge"

    fun screenShareFrameRate(framesPerSecond: Int): String = "element_call_screen_share_frame_rate_$framesPerSecond"

    fun screenShareAudioBitrate(bitrate: Int): String = "element_call_screen_share_audio_bitrate_$bitrate"

    const val PREFERENCES_EQUAL_GRID = "element_call_preferences_equal_grid"

    /** Lattice: opt-in watching of screen shares. */
    const val PREFERENCES_WATCH_AUTOMATICALLY = "element_call_preferences_watch_automatically"

    // Lattice: voice activity or push to talk.
    fun preferencesInputMode(mode: ElementCallInputMode): String = "element_call_preferences_input_mode_${mode.name.lowercase()}"
    const val PREFERENCES_AUTO_SENSITIVITY = "element_call_preferences_auto_sensitivity"
    const val PREFERENCES_VOICE_METER = "element_call_preferences_voice_meter"
    const val PREFERENCES_VOICE_THRESHOLD = "element_call_preferences_voice_threshold"
    const val PREFERENCES_SENSITIVITY = "element_call_preferences_sensitivity"
    fun preferencesPushToTalkKey(key: ElementCallPushToTalkKey): String = "element_call_preferences_push_to_talk_key_${key.name.lowercase()}"
    const val PREFERENCES_RELEASE_DELAY = "element_call_preferences_release_delay"
    const val PREFERENCES_PUSH_TO_TALK_SOUNDS = "element_call_preferences_push_to_talk_sounds"
    fun preferencesNoiseSuppression(noiseSuppression: ElementCallNoiseSuppression): String =
        "element_call_preferences_noise_suppression_${noiseSuppression.name.lowercase()}"
    const val DEVELOPER_OPTIONS_ECHO_CANCELLATION = "element_call_developer_options_echo_cancellation"
    const val DEVELOPER_OPTIONS_AUTO_GAIN_CONTROL = "element_call_developer_options_auto_gain_control"
    const val PUSH_TO_TALK = "element_call_push_to_talk"
    const val SHARE_VIEWERS_SHEET = "element_call_share_viewers_sheet"
    const val OWN_SHARE_VIEWERS = "element_call_own_share_viewers"
    const val TILE_VOLUME_STOP_WATCHING = "element_call_tile_volume_stop_watching"

    fun watchStream(memberId: String): String = "element_call_watch_stream_$memberId"

    fun stopWatching(memberId: String): String = "element_call_stop_watching_$memberId"

    fun shareViewers(memberId: String): String = "element_call_share_viewers_$memberId"

    /** A tile's volume, opened by a long press on it. */
    const val TILE_VOLUME_SHEET = "element_call_tile_volume_sheet"
    const val TILE_VOLUME_SLIDER = "element_call_tile_volume_slider"
    const val TILE_VOLUME_VALUE = "element_call_tile_volume_value"
    const val TILE_VOLUME_MUTE = "element_call_tile_volume_mute"
    const val TILE_VOLUME_RESET = "element_call_tile_volume_reset"

    /** A failed MSC join's way back (043 R18a). */
    const val FAILURE_USE_ROOM_STATE = "element_call_failure_use_room_state"

    /** The bar's fifth control and what it opens (feature-hq 009 R17), spelt as iOS spells them for the interop rig. */
    const val CONTROLS_MORE = "controlsMore"
    const val MORE_SHEET = "moreSheet"

    /** Lattice: the control bar's pill, whose width the stage is told (controlsBarWidth). */
    const val CONTROLS_PILL = "controlsPill"

    /** Lattice: the connection's signal bars in the top bar, and the sheet they open. */
    const val SIGNAL_BARS = "signalBars"
    const val CONNECTION_SHEET = "connectionSheet"

    /** Lattice: a focused tile's buttons, to fullscreen and back to every tile. */
    const val FOCUS_EXPAND = "focusExpand"
    const val FOCUS_BACK = "focusBack"

    /** Lattice: deafen in the minimized call's bar. */
    const val MINIMIZED_DEAFEN = "minimizedDeafen"
    const val MINIMIZED_CAMERA = "minimizedCamera"
    const val MINIMIZED_SCREEN_SHARE = "minimizedScreenShare"

    /** The hand and the share, as the bar's own control or as the More sheet's row. */
    const val RAISED_HAND = "raisedHand"
    const val SCREEN_SHARE = "screenShare"

    /** What opens the picker, the bar's control or the More sheet's row; the picker; each reaction by its catalogue name. */
    const val REACTIONS = "reactions"
    const val REACTION_SHEET = "reactionSheet"

    fun reaction(name: String): String = "reaction.$name"

    /** The raised-hand banner's Cancel, which lowers our hand. */
    const val LOWER_HAND = "lowerHand"
}
