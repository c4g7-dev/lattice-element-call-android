/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.ui

import io.element.android.call.api.ElementCallRoomMember
import io.element.android.call.api.ElementCallShareViewer
import io.element.android.call.api.rtc.id.UserId
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

/**
 * Lattice: one person who sees a screen share, as the list behind the eye names them.
 *
 * @property userId who.
 * @property roomMember their name and avatar in the room, when known.
 * @property isYou this is us: "You", first in the list.
 * @property isOlderApp on an app that receives every share, so that can see it: the list says so under the name.
 */
data class CallShareViewer(
    val userId: UserId,
    val roomMember: ElementCallRoomMember?,
    val isYou: Boolean,
    val isOlderApp: Boolean,
) {
    val displayName: String get() = callDisplayName(roomMember, userId)
}

/** Lattice: the list's order: us first, then by name, as the desktop sorts it. */
internal fun List<ElementCallShareViewer>.toCallShareViewers(
    roomMembers: Map<UserId, ElementCallRoomMember>,
    ownUserId: UserId?,
): ImmutableList<CallShareViewer> = map { viewer ->
    CallShareViewer(
        userId = viewer.userId,
        roomMember = roomMembers[viewer.userId],
        isYou = viewer.userId == ownUserId,
        isOlderApp = viewer.isOlderApp,
    )
}
    .sortedWith(compareBy<CallShareViewer> { !it.isYou }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.displayName })
    .toImmutableList()

/**
 * Lattice: a remote share tile as opt-in watching has it: not watched, it has no video to open and offers Watch stream;
 * either way it carries who sees it. Every other tile as it is; every share watched where the call does not choose.
 */
internal fun CallTileData.withWatching(
    watchedShares: Set<String>?,
    shareViewers: Map<String, List<ElementCallShareViewer>>,
    roomMembers: Map<UserId, ElementCallRoomMember>,
    ownUserId: UserId?,
): CallTileData {
    if (!isScreenShare || isLocal) return this
    // Each of a member's shares on its own, by its share key.
    val isWatched = watchedShares == null || shareKey in watchedShares
    return copy(
        isUnwatchedShare = !isWatched,
        hasVideo = hasVideo && isWatched,
        viewers = shareViewers[shareKey].orEmpty().toCallShareViewers(roomMembers, ownUserId),
    )
}
