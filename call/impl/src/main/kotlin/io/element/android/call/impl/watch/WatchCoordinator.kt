/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.watch

import io.element.android.call.impl.util.runCatchingExceptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Lattice: opt-in watching for one call (spec-watching): which remote shares this device receives, what it tells the other
 * members about that, and who sees each share, ours included.
 *
 * Fed by the controller - the members, the shares, the user's choices and the messages received - and read through
 * [outcome]. Every entry point takes the same lock, so it can be called from any thread; the timers run in [scope], which
 * ends with the call, on [clock], which a test drives.
 *
 * @param roomId the call's room, which every message names and every message received must.
 * @param ownDevice ours: never a remote member or a remote sharer.
 * @param scope where the timers run; it ends with the call.
 * @param clock the time now, in ms, on a clock that never goes back.
 * @param isAutomatic whether shares are watched as they start, as the setting was at the join.
 * @param send sends a message to some of the call's devices; a failure is logged there, and not retried.
 */
internal class WatchCoordinator(
    private val roomId: String,
    private val ownDevice: WatchDevice,
    private val scope: CoroutineScope,
    private val clock: () -> Long,
    isAutomatic: Boolean,
    private val send: suspend (contentJson: String, recipients: List<WatchDevice>) -> Unit,
) {
    /**
     * @property watchedShares the remote shares received here, by their sharer's member id.
     * @property viewers who sees each share, by its sharer's member id: every running remote share and ours.
     */
    data class Outcome(
        val watchedShares: Set<String>,
        val viewers: Map<String, List<WatchViewer>>,
    )

    private val lock = Any()
    private val viewers = WatchViewers(ownDevice, joinedAt = clock())
    private val intents = WatchIntents()
    private var isAutomatic = isAutomatic

    /** Every member with a device, by member id, ours included. */
    private var members: Map<String, WatchDevice> = emptyMap()

    /**
     * The members whose device nothing vouches for (a membership in the MSC format that did not come encrypted): no message
     * can name their share, so it is received as before this protocol unless stopped here ([stoppedWithoutDevice]), and
     * nobody is counted for it.
     */
    private var withoutDevice: Set<String> = emptySet()
    private val stoppedWithoutDevice = mutableSetOf<String>()

    /** The remote shares the roster has, by member id, whether or not their member is known yet. */
    private var remoteSharerIds: Set<String> = emptySet()

    /** Our member id while we share, else null. */
    private var ownSharerId: String? = null

    /** The running remote shares with a known member, by member id. */
    private var shares: Map<String, WatchDevice> = emptyMap()

    /** What every member was last told we watch. */
    private var told: Set<WatchDevice> = emptySet()
    private var isTellingScheduled = false

    /** Devices that appeared and are owed our state. */
    private val introductions = mutableSetOf<WatchDevice>()
    private var isIntroductionScheduled = false

    private var tick: Job? = null
    private var tickAt: Long? = null

    private val _outcome = MutableStateFlow(Outcome(watchedShares = emptySet(), viewers = emptyMap()))
    val outcome: StateFlow<Outcome> = _outcome.asStateFlow()

    /**
     * The call's members with a device, by member id, ours included, and those without one. A device that appears is told our
     * state within a second.
     */
    fun setMembers(devices: Map<String, WatchDevice>, withoutDevice: Set<String> = emptySet()) = update {
        val now = clock()
        val left = members.values.toSet() - devices.values.toSet()
        members = devices
        this.withoutDevice = withoutDevice - devices.keys
        stoppedWithoutDevice.retainAll(this.withoutDevice)
        val appeared = viewers.setMembers(devices.values.toSet(), now)
        reconcileShares(now)
        // After the shares: a sharer who left has ended their share too, and is then forgotten, not kept for the grace.
        left.forEach { intents.sharerLeft(it) }
        introduce(appeared)
    }

    /** The remote shares by their member id, and ours while we share. On the first call after the join every one appears. */
    fun setShares(remoteSharerIds: Set<String>, ownSharerId: String?) = update {
        this.remoteSharerIds = remoteSharerIds
        this.ownSharerId = ownSharerId
        reconcileShares(clock())
    }

    /** Watch stream: its picture and its sound. */
    fun watch(memberId: String) = update {
        shares[memberId]?.let { intents.watch(it) }
        stoppedWithoutDevice -= memberId
    }

    /** Stop watching, which the automatic rules then leave alone. */
    fun stopWatching(memberId: String) = update {
        shares[memberId]?.let { intents.stop(it) }
        if (memberId in withoutDevice) stoppedWithoutDevice += memberId
    }

    /** Watch streams automatically: turned on, every running share not stopped by hand is watched; off changes nothing running. */
    fun setAutomatic(automatic: Boolean) = update {
        if (automatic && !isAutomatic) intents.automaticTurnedOn()
        isAutomatic = automatic
    }

    /** A message of [WatchingCodec.EVENT_TYPE] as it arrived. Dropped unless encrypted and valid for this call. */
    fun receive(sender: String, contentJson: String, isEncrypted: Boolean) {
        if (!isEncrypted) {
            Timber.w("ElementCall: dropped a watching message from $sender that was not encrypted")
            return
        }
        val message = WatchingCodec.decode(contentJson, roomId)
        if (message == null) {
            Timber.w("ElementCall: dropped a watching message from $sender that is not one for this call")
            return
        }
        update { viewers.receive(WatchDevice(sender, message.deviceId), message.watching, clock()) }
    }

    private fun reconcileShares(now: Long) {
        val current = remoteSharerIds
            .mapNotNull { memberId -> members[memberId]?.takeIf { it != ownDevice }?.let { memberId to it } }
            .toMap()
        val running = current.values.toSet()
        val before = shares.values.toSet()
        (before - running).forEach { intents.shareEnded(it, now) }
        // Read as a share appears, never again: a call that stops being one to one leaves a running share as it is.
        val isOneToOne = members.values.map { it.userId }.filter { it != ownDevice.userId }.toSet().size == 1
        (running - before).forEach { intents.shareAppeared(it, now, isAutomatic = isAutomatic, isOneToOne = isOneToOne) }
        shares = current
    }

    private inline fun update(block: () -> Unit) {
        synchronized(lock) {
            block()
            publish()
        }
    }

    private fun publish() {
        val now = clock()
        val watched = intents.watched
        _outcome.value = Outcome(
            watchedShares = shares.filterValues { it in watched }.keys +
                remoteSharerIds.filter { it in withoutDevice && it !in stoppedWithoutDevice },
            viewers = buildMap {
                shares.forEach { (memberId, sharer) -> put(memberId, viewers.viewersOf(sharer, isWatchedHere = sharer in watched, now = now)) }
                ownSharerId?.let { put(it, viewers.viewersOf(ownDevice, isWatchedHere = false, now = now)) }
            },
        )
        if (watched != told) scheduleTelling()
        scheduleTick(now)
    }

    /** Every member, a moment after the first change, so that one message carries several. */
    private fun scheduleTelling() {
        if (isTellingScheduled) return
        isTellingScheduled = true
        scope.launch {
            delay(TELL_DELAY_MS)
            val message = synchronized(lock) {
                isTellingScheduled = false
                val watching = intents.watched
                if (watching == told) return@launch
                told = watching
                encode(watching) to remoteDevices()
            }
            sendLogged(message.first, message.second)
        }
    }

    /** Each device that appeared, batched over a second, even when we watch nothing: that is how it knows we speak this. */
    private fun introduce(devices: Set<WatchDevice>) {
        if (devices.isEmpty()) return
        introductions += devices
        if (isIntroductionScheduled) return
        isIntroductionScheduled = true
        scope.launch {
            delay(INTRODUCTION_DELAY_MS)
            val message = synchronized(lock) {
                isIntroductionScheduled = false
                val stillHere = members.values.toSet()
                val recipients = introductions.filter { it in stillHere }
                introductions.clear()
                if (recipients.isEmpty()) return@launch
                encode(intents.watched) to recipients
            }
            sendLogged(message.first, message.second)
        }
    }

    /** At the next moment the viewers change by themselves: a silent device becoming an older app. */
    private fun scheduleTick(now: Long) {
        val at = viewers.nextChangeAt(now)
        if (at == tickAt) return
        tick?.cancel()
        tickAt = at
        if (at == null) return
        tick = scope.launch {
            delay(at - now)
            update { tickAt = null }
        }
    }

    private fun remoteDevices(): List<WatchDevice> = members.values.filter { it != ownDevice }.distinct()

    private fun encode(watching: Set<WatchDevice>) = WatchingCodec.encode(roomId, ownDevice.deviceId, watching)

    private suspend fun sendLogged(contentJson: String, recipients: List<WatchDevice>) {
        if (recipients.isEmpty()) return
        runCatchingExceptions { send(contentJson, recipients) }
            .onFailure { Timber.w(it, "ElementCall: could not tell ${recipients.size} devices what we watch") }
    }

    companion object {
        /** How long after a change of what we watch the members are told, so that several changes go as one. */
        const val TELL_DELAY_MS = 250L

        /** How long devices that appear are gathered before they are told our state, at most. */
        const val INTRODUCTION_DELAY_MS = 1_000L
    }
}
