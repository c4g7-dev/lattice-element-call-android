/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.api.rtc

import io.element.android.call.api.rtc.id.UserId

/**
 * What a tile is: a person, or a screen they are sharing.
 *
 * Not a [MatrixRtcStreamKind]. A person tile draws the member's camera and carries their microphone
 * state; a share tile draws the screen. Which stream a tile draws is [videoStreamKind], so nothing
 * guesses it - and a microphone can never be spelled as a tile.
 */
enum class MatrixRtcTileKind {
    PERSON,
    SCREEN_SHARE,

    /** Lattice: a member's second screen share, a tile of its own after their first. */
    SCREEN_SHARE_2,

    /** Lattice: a member's third screen share. */
    SCREEN_SHARE_3,
    ;

    /** The stream this kind of tile draws: what [MatrixRtcMediaSession.videoFrames] and [MatrixRtcMediaSession.setVideoConstraints] take. */
    val videoStreamKind: MatrixRtcStreamKind
        get() = when (this) {
            PERSON -> MatrixRtcStreamKind.CAMERA
            SCREEN_SHARE -> MatrixRtcStreamKind.SCREEN_SHARE
            SCREEN_SHARE_2 -> MatrixRtcStreamKind.SCREEN_SHARE_2
            SCREEN_SHARE_3 -> MatrixRtcStreamKind.SCREEN_SHARE_3
        }

    /** What this kind of tile plays: a person's voice, a share's sound. */
    val audioStreamKind: MatrixRtcStreamKind
        get() = when (this) {
            PERSON -> MatrixRtcStreamKind.MICROPHONE
            SCREEN_SHARE -> MatrixRtcStreamKind.SCREEN_SHARE_AUDIO
            SCREEN_SHARE_2 -> MatrixRtcStreamKind.SCREEN_SHARE_AUDIO_2
            SCREEN_SHARE_3 -> MatrixRtcStreamKind.SCREEN_SHARE_AUDIO_3
        }

    /** Lattice: a screen share, whichever its number. */
    val isScreenShare: Boolean get() = this != PERSON

    /** Lattice: which of its member's shares this is, 1 to 3; null for a person. */
    val screenShareNumber: Int? get() = videoStreamKind.screenShareNumber

    companion object {
        /** Lattice: the tile of share [number], 1 to [MatrixRtcStreamKind.MAX_SCREEN_SHARES]; null for any other number. */
        fun screenShare(number: Int): MatrixRtcTileKind? = when (number) {
            1 -> SCREEN_SHARE
            2 -> SCREEN_SHARE_2
            3 -> SCREEN_SHARE_3
            else -> null
        }
    }
}

/**
 * A tile's identity: one member, and whether this is them or their screen.
 *
 * Stable while the tile is in the call; a member's person tile keeps it when their screen share
 * starts and stops. The media plane is reached through [MatrixRtcTileKind.videoStreamKind].
 */
data class MatrixRtcTileId(
    val memberId: String,
    val kind: MatrixRtcTileKind,
)

/**
 * Lattice: how a screen share is named where shares are keyed by one string ([io.element.android.call.api.ElementCallSnapshot.watchedShares],
 * [io.element.android.call.api.ElementCallSnapshot.shareViewers], [io.element.android.call.api.ElementCallController.setWatching],
 * [MatrixRtcMediaSession.setWatchedShares]): its sharer's member id for their first share, as when a member had one share
 * at most, and `<member id>#2` or `#3` for a second or third. Null for a person tile.
 */
val MatrixRtcTileId.shareKey: String?
    get() = kind.screenShareNumber?.let { screenShareKey(memberId, it) }

/** Lattice: the key of share [number] of [memberId], see [shareKey]. */
fun screenShareKey(memberId: String, number: Int): String = if (number == 1) memberId else "$memberId$SHARE_NUMBER_SEPARATOR$number"

/**
 * Lattice: the share tile a [shareKey] names. A member id is never taken for a further share: the core mints them as hex,
 * so only a key made by [screenShareKey] ends in `#2` or `#3`.
 */
fun screenShareTileOf(shareKey: String): MatrixRtcTileId {
    val number = shareKey.substringAfterLast(SHARE_NUMBER_SEPARATOR, missingDelimiterValue = "").toIntOrNull()
    val kind = number?.takeIf { it > 1 }?.let { MatrixRtcTileKind.screenShare(it) }
        ?: return MatrixRtcTileId(shareKey, MatrixRtcTileKind.SCREEN_SHARE)
    return MatrixRtcTileId(shareKey.substringBeforeLast(SHARE_NUMBER_SEPARATOR), kind)
}

private const val SHARE_NUMBER_SEPARATOR = '#'

/**
 * One renderable stream, as the core ranks it. A member sharing their screen is two tiles, and one more for each further
 * share.
 */
data class MatrixRtcTile(
    val id: MatrixRtcTileId,
    val userId: UserId,
    val deviceId: String?,
    /** Sorts above every other tile and is not displaced by ranking; a screen share, today. */
    val isHero: Boolean,
    /** This tile's own stream is present and unmuted. On a share tile it is the share. */
    val hasVideo: Boolean,
    /** The member's microphone is absent or muted. The same on every tile the member owns. */
    val isMicrophoneMuted: Boolean,
    /** Speaking now, as the transport hears it. Not damped: only the order is, so a tile can be speaking and not move. */
    val isSpeaking: Boolean,
    /** Server-clock milliseconds, null when the hand is down. */
    val handRaisedAtMs: Long?,
    /** Place in the raised-hand queue over the whole call, 1 for the earliest; null when the hand is down. The core's order, never re-sorted. */
    val handRaisedPosition: Int?,
    /** Draw the avatar over a remote tile that is not [MatrixRtcConnectionState.CONNECTED]: [hasVideo] does not move for it. */
    val connection: MatrixRtcConnectionState,
    /** Draw the avatar over a tile that has one, whatever [hasVideo] says. Always null on our own tile. */
    val unableToDecrypt: MatrixRtcUnableToDecrypt?,
)

/**
 * One of a member's streams, of any kind: what per-stream state - frame flows, constraints, receive
 * statistics - is keyed by. Not a [MatrixRtcTileId], which names a renderable tile; this can name a
 * microphone.
 */
data class MatrixRtcStreamRef(
    val memberId: String,
    val kind: MatrixRtcStreamKind,
)

/**
 * A tile's place in the order: enough to place it, and to draw it as an avatar with a name when
 * its full record is outside the detail window.
 */
data class MatrixRtcTileRef(
    val id: MatrixRtcTileId,
    val userId: UserId,
    val isHero: Boolean,
)

/**
 * Every remote tile in the call, in the core's rank order, and the full records it sent for them.
 *
 * Render [order] as given: the core already ranked and damped it, and a re-sort fights that. Our own
 * tile is never in it, see [MatrixRtcLocalState].
 */
data class MatrixRtcTileRoster(
    val order: List<MatrixRtcTileRef>,
    /** Keyed by identity: the core sends a subsequence of [order], so joining by index is wrong. */
    val detail: Map<MatrixRtcTileId, MatrixRtcTile>,
) {
    /** The tiles of [order] that have a full record, still in rank order. */
    val ranked: List<MatrixRtcTile>
        get() = order.mapNotNull { detail[it.id] }

    companion object {
        val EMPTY = MatrixRtcTileRoster(order = emptyList(), detail = emptyMap())
    }
}

/**
 * Facts about us, which change when the local user acts rather than when the call moves.
 */
data class MatrixRtcLocalState(
    /** Our camera tile. Never ranked, never a hero. */
    val tile: MatrixRtcTile,
    /**
     * Whether a screen-share publication of ours is up and unmuted.
     *
     * Derived from the publication, not from what we asked for, so it goes false however the share ended.
     */
    val isScreenSharing: Boolean,
)

/**
 * A member's person tile as the transport's roster describes them, unranked and never a hero.
 *
 * For the moment before the core publishes a tile of its own - our own in particular, which only
 * arrives once our membership reaches the core's roster - and for fixtures. Not speaking: the
 * roster does not carry it.
 */
fun MatrixRtcParticipant.personTile() = MatrixRtcTile(
    id = MatrixRtcTileId(memberId, MatrixRtcTileKind.PERSON),
    userId = userId,
    deviceId = deviceId,
    isHero = false,
    hasVideo = streams.any { it.kind == MatrixRtcStreamKind.CAMERA && !it.isMuted },
    isMicrophoneMuted = streams.none { it.kind == MatrixRtcStreamKind.MICROPHONE && !it.isMuted },
    isSpeaking = false,
    handRaisedAtMs = null,
    handRaisedPosition = null,
    connection = connection,
    unableToDecrypt = unableToDecrypt,
)
