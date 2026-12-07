/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.watch

/** Lattice: one person who sees a share, see [WatchViewers.viewersOf]. */
internal data class WatchViewer(val userId: String, val isOlderApp: Boolean)

/**
 * Lattice: what every other device of the call has said it watches, and who sees each share (spec-watching §1 Receiving, §3).
 * Plain state on a clock the caller passes in: no timers, no threads.
 *
 * @param ownDevice ours: never a remote member, and never a watcher of anything but through [viewersOf]'s own flag.
 * @param joinedAt when we joined: an older app is counted from then at the earliest.
 */
internal class WatchViewers(private val ownDevice: WatchDevice, private val joinedAt: Long) {
    /**
     * What a device's latest message says it receives: every share by number in [shares], or from an older app, which sends
     * none, the devices whose first share it watches in [watching].
     */
    private data class Said(val watching: Set<WatchDevice>, val shares: Set<WatchShare>?) {
        /** Whether it receives [share], which is its sharer's first running share when [isFirst]. */
        fun watches(share: WatchShare, isFirst: Boolean): Boolean =
            if (shares != null) share in shares else isFirst && share.sharer in watching
    }

    /**
     * @property firstSeenAt when it was first seen, or our join if later: it is an older app [OLDER_APP_MS] on if it never speaks.
     * @property speaks it has sent one valid message: it speaks the protocol, and is never an older app.
     * @property said what its latest message says it receives.
     */
    private data class Record(
        val firstSeenAt: Long,
        val speaks: Boolean = false,
        val said: Said = NOTHING,
    )

    private data class Kept<T>(val value: T, val since: Long)

    /** Every remote member device now, our own other devices included. */
    private val members = LinkedHashMap<WatchDevice, Record>()

    /** Who left, for [KEEP_MS], so a device that comes straight back counts again as it did. */
    private val departed = HashMap<WatchDevice, Kept<Record>>()

    /** The latest message of a watcher that is not a member yet, for [KEEP_MS]; the oldest goes past [MAX_PENDING]. */
    private val pending = LinkedHashMap<WatchDevice, Kept<Said>>()

    /** The remote member devices, now [devices] less ours; returns the ones that appeared, which are told our state. */
    fun setMembers(devices: Set<WatchDevice>, now: Long): Set<WatchDevice> {
        expire(now)
        val remote = devices - ownDevice
        val appeared = remote - members.keys
        (members.keys - remote).forEach { device -> departed[device] = Kept(members.getValue(device), now) }
        members.keys.retainAll(remote)
        for (device in appeared) {
            // One that comes back keeps what it said; its silence, as the desktop counts it, starts again.
            val since = maxOf(now, joinedAt)
            val record = departed.remove(device)?.value?.copy(firstSeenAt = since) ?: Record(firstSeenAt = since)
            val kept = pending.remove(device)
            members[device] = if (kept != null) record.copy(speaks = true, said = kept.value) else record
        }
        return appeared
    }

    /**
     * A valid message from [watcher]: its state replaces what was known, kept aside while it is not a member. [shares] is
     * every share it watches by number, null from an older app, whose [watching] each mean that sharer's first share.
     */
    fun receive(watcher: WatchDevice, watching: Set<WatchDevice>, now: Long, shares: Set<WatchShare>? = null) {
        expire(now)
        if (watcher == ownDevice) return
        val said = Said(watching, shares)
        val record = members[watcher]
        if (record != null) {
            members[watcher] = record.copy(speaks = true, said = said)
            return
        }
        pending.remove(watcher)
        while (pending.size >= MAX_PENDING) pending.remove(pending.keys.first())
        pending[watcher] = Kept(said, now)
    }

    /** Who sees the first share of [sharer], the one share a device had before it could run several: see the other [viewersOf]. */
    fun viewersOf(sharer: WatchDevice, isWatchedHere: Boolean, now: Long): List<WatchViewer> =
        viewersOf(WatchShare(sharer, 1), isFirst = true, isWatchedHere = isWatchedHere, now = now)

    /**
     * Who sees [share]: each person other than the sharer, once, watching if any of their devices says it watches it, else an
     * older app if any of their devices has been here [OLDER_APP_MS] without a word, which counts for every share. An older
     * app that speaks names a device for its first share only: [isFirst] says whether [share] is that, its sharer's
     * lowest-numbered share running now. We watching it ourselves is [isWatchedHere], which needs no message. Sorted by user id.
     */
    fun viewersOf(share: WatchShare, isFirst: Boolean, isWatchedHere: Boolean, now: Long): List<WatchViewer> {
        val sharer = share.sharer
        val people = HashMap<String, Boolean>()
        if (isWatchedHere && sharer.userId != ownDevice.userId) people[ownDevice.userId] = true
        for ((device, record) in members) {
            if (device.userId == sharer.userId) continue
            when {
                record.speaks -> if (record.said.watches(share, isFirst)) people[device.userId] = true
                now - record.firstSeenAt >= OLDER_APP_MS -> people.putIfAbsent(device.userId, false)
            }
        }
        return people.entries
            .map { (userId, isWatching) -> WatchViewer(userId, isOlderApp = !isWatching) }
            .sortedBy { it.userId }
    }

    /** When a device still silent becomes an older app, the next moment [viewersOf] can change on its own; null if none will. */
    fun nextChangeAt(now: Long): Long? = members.values
        .filter { !it.speaks }
        .map { it.firstSeenAt + OLDER_APP_MS }
        .filter { it > now }
        .minOrNull()

    private fun expire(now: Long) {
        departed.values.removeAll { now - it.since >= KEEP_MS }
        pending.values.removeAll { now - it.since >= KEEP_MS }
    }

    companion object {
        /** How long a device is here without a word before it is taken for an older app. */
        const val OLDER_APP_MS = 10_000L

        /** How long a message from a device not in the call yet, and the state of one that left, is kept. */
        const val KEEP_MS = 30_000L

        /** The most watchers kept waiting for their membership. */
        const val MAX_PENDING = 64

        private val NOTHING = Said(watching = emptySet(), shares = null)
    }
}
