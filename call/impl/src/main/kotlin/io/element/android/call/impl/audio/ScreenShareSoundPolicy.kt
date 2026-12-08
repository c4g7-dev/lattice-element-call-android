/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.audio

/**
 * Lattice: whether somebody starting to share their screen makes a sound, as on the desktop (Element Call's
 * `newScreenShare$`): whenever the number of shares running rises, counted from none, so a share already running when
 * we join is announced too. Only other people's shares are counted here: our own makes no sound.
 *
 * Deafened, the count still follows, without a sound; and shares that start close together make one sound rather than
 * a clipped one each.
 */
internal class ScreenShareSoundPolicy {
    private var shares = 0
    private var lastPlayedAtMs: Long? = null
    private var isSilenced = false

    /**
     * [count] other people's shares run now, at [atMs]: whether to play the sound. Records the start of a sound it
     * allows. [isDeafened] silences it, as every call sound but the user's own cues.
     */
    fun shouldPlay(count: Int, atMs: Long, isDeafened: Boolean): Boolean {
        val isNew = count > shares
        shares = count
        if (!isNew || isDeafened || isSilenced) return false
        val last = lastPlayedAtMs
        if (last != null && atMs - last < SOUND_LENGTH_MS) return false
        lastPlayedAtMs = atMs
        return true
    }

    /** For good: the call has ended for us. */
    fun silence() {
        isSilenced = true
    }

    companion object {
        /** `element_call_screen_share_started.mp3`'s length; the asset is pinned by its hash, so this cannot drift from it. */
        const val SOUND_LENGTH_MS = 1_025L
    }
}
