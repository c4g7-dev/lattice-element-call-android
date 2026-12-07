/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.watch

/**
 * Lattice: which remote shares this device watches, per sharer device (spec-watching §2). Plain state on a clock the caller
 * passes in.
 *
 * A share appearing is watched when shares are watched automatically, when the call is one to one, or when the same sharer's
 * previous share was watched and ended less than [GRACE_MS] ago. Stop watching sticks for that share and, within the grace,
 * for the next one; turning the setting on watches every running share that was not stopped by hand.
 *
 * One device's second and third shares have rules of their own (spec-multistream): [WatchCoordinator] keeps one of these per
 * share number, so a share's choice carries over only to the next share of the same number.
 */
internal class WatchIntents {
    private data class Intent(val isWatched: Boolean, val isStopped: Boolean)

    private data class Ended(val wasWatched: Boolean, val wasStopped: Boolean, val endedAt: Long)

    private val running = LinkedHashMap<WatchDevice, Intent>()
    private val ended = HashMap<WatchDevice, Ended>()

    /** The running shares watched now. */
    val watched: Set<WatchDevice>
        get() = running.filterValues { it.isWatched }.keys.toSet()

    fun isWatched(sharer: WatchDevice): Boolean = running[sharer]?.isWatched == true

    /** A share of [sharer] appeared: on our join, every share already running did. */
    fun shareAppeared(sharer: WatchDevice, now: Long, isAutomatic: Boolean, isOneToOne: Boolean) {
        if (sharer in running) return
        val previous = ended.remove(sharer)?.takeIf { now - it.endedAt < GRACE_MS }
        running[sharer] = when {
            previous?.wasStopped == true -> Intent(isWatched = false, isStopped = true)
            previous?.wasWatched == true -> Intent(isWatched = true, isStopped = false)
            else -> Intent(isWatched = isAutomatic || isOneToOne, isStopped = false)
        }
    }

    /** The share of [sharer] ended: not watched, and what it was is kept for [GRACE_MS]. */
    fun shareEnded(sharer: WatchDevice, now: Long) {
        val intent = running.remove(sharer) ?: return
        ended[sharer] = Ended(wasWatched = intent.isWatched, wasStopped = intent.isStopped, endedAt = now)
        ended.values.removeAll { now - it.endedAt >= GRACE_MS }
    }

    /** [sharer] left the call: forgotten. */
    fun sharerLeft(sharer: WatchDevice) {
        running.remove(sharer)
        ended.remove(sharer)
    }

    /** Watch stream. */
    fun watch(sharer: WatchDevice) {
        if (sharer in running) running[sharer] = Intent(isWatched = true, isStopped = false)
    }

    /** Stop watching: and the automatic rules leave it so. */
    fun stop(sharer: WatchDevice) {
        if (sharer in running) running[sharer] = Intent(isWatched = false, isStopped = true)
    }

    /** Watch streams automatically was turned on: every running share not stopped by hand is watched. */
    fun automaticTurnedOn() {
        running.entries.forEach { entry -> if (!entry.value.isStopped) entry.setValue(entry.value.copy(isWatched = true)) }
    }

    companion object {
        /** How long the intent for a sharer's share outlives it, for the next one to take over. */
        const val GRACE_MS = 60_000L
    }
}
