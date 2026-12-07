/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.watch

import io.element.android.call.api.rtc.screenShareTileOf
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
 * A device can run several shares (spec-multistream): each is named by its share key
 * ([io.element.android.call.api.rtc.screenShareKey]), its sharer's member id for a first share as when there was one,
 * `<member id>#2` for a second, and is watched, stopped and counted on its own.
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
     * @property watchedShares the remote shares received here, by share key.
     * @property viewers who sees each share, by share key: every running remote share and ours.
     */
    data class Outcome(
        val watchedShares: Set<String>,
        val viewers: Map<String, List<WatchViewer>>,
    )

    private val lock = Any()
    private val viewers = WatchViewers(ownDevice, joinedAt = clock())

    /** The rules per share number: a share's choice carries over to the next share of its number only. */
    private val intents = HashMap<Int, WatchIntents>()
    private var isAutomatic = isAutomatic

    /** Every member with a device, by member id, ours included. */
    private var members: Map<String, WatchDevice> = emptyMap()

    /**
     * The members whose device nothing vouches for (a membership in the MSC format that did not come encrypted): no message
     * can name their share, so it is received as before this protocol unless stopped here ([stoppedWithoutDevice], by share
     * key), and nobody is counted for it.
     */
    private var withoutDevice: Set<String> = emptySet()
    private val stoppedWithoutDevice = mutableSetOf<String>()

    /** The remote shares the roster has, by share key, whether or not their member is known yet. */
    private var remoteShareKeys: Set<String> = emptySet()

    /** Our member id while we share, else null: the key of our one share, as this app runs one. */
    private var ownSharerId: String? = null

    /** The running remote shares with a known member, by share key. */
    private var shares: Map<String, WatchShare> = emptyMap()

    /** What every member was last told we watch: the shares, and the devices whose first share they include. */
    private var told: Told = Told(emptySet(), emptySet())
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
        stoppedWithoutDevice.retainAll { memberIdOf(it) in this.withoutDevice }
        val appeared = viewers.setMembers(devices.values.toSet(), now)
        reconcileShares(now)
        // After the shares: a sharer who left has ended their shares too, and is then forgotten, not kept for the grace.
        left.forEach { device -> intents.values.forEach { it.sharerLeft(device) } }
        introduce(appeared)
    }

    /**
     * The remote shares by share key (a member's id alone for their first share), and ours while we share. On the first call
     * after the join every one appears.
     */
    fun setShares(remoteShareKeys: Set<String>, ownSharerId: String?) = update {
        this.remoteShareKeys = remoteShareKeys
        this.ownSharerId = ownSharerId
        reconcileShares(clock())
    }

    /** Watch stream, for the share [shareKey]: its picture and its sound. */
    fun watch(shareKey: String) = update {
        shares[shareKey]?.let { intentsOf(it.number).watch(it.sharer) }
        stoppedWithoutDevice -= shareKey
    }

    /** Stop watching the share [shareKey], which the automatic rules then leave alone. */
    fun stopWatching(shareKey: String) = update {
        shares[shareKey]?.let { intentsOf(it.number).stop(it.sharer) }
        if (memberIdOf(shareKey) in withoutDevice) stoppedWithoutDevice += shareKey
    }

    /** Watch streams automatically: turned on, every running share not stopped by hand is watched; off changes nothing running. */
    fun setAutomatic(automatic: Boolean) = update {
        if (automatic && !isAutomatic) intents.values.forEach { it.automaticTurnedOn() }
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
        update { viewers.receive(WatchDevice(sender, message.deviceId), message.watching, clock(), message.shares) }
    }

    private fun reconcileShares(now: Long) {
        val current = remoteShareKeys
            .mapNotNull { key ->
                val tile = screenShareTileOf(key)
                val number = tile.kind.screenShareNumber ?: return@mapNotNull null
                members[tile.memberId]?.takeIf { it != ownDevice }?.let { key to WatchShare(it, number) }
            }
            .toMap()
        val running = current.values.toSet()
        val before = shares.values.toSet()
        (before - running).forEach { intentsOf(it.number).shareEnded(it.sharer, now) }
        // Read as a share appears, never again: a call that stops being one to one leaves a running share as it is.
        val isOneToOne = members.values.map { it.userId }.filter { it != ownDevice.userId }.toSet().size == 1
        (running - before).forEach {
            intentsOf(it.number).shareAppeared(it.sharer, now, isAutomatic = isAutomatic, isOneToOne = isOneToOne)
        }
        shares = current
    }

    private fun intentsOf(number: Int): WatchIntents = intents.getOrPut(number) { WatchIntents() }

    private fun memberIdOf(shareKey: String): String = screenShareTileOf(shareKey).memberId

    /** The running remote shares watched now. */
    private fun watchedShares(): Set<WatchShare> =
        intents.flatMapTo(mutableSetOf()) { (number, intents) -> intents.watched.map { WatchShare(it, number) } }

    /** The number of [sharer]'s first share, its lowest running now: what an older app shows of it. Ours is our one share. */
    private fun firstShareOf(sharer: WatchDevice): Int? = when (sharer) {
        ownDevice -> 1.takeIf { ownSharerId != null }
        else -> shares.values.filter { it.sharer == sharer }.minOfOrNull { it.number }
    }

    /** What we tell: [watched], and as an older app reads it, the devices whose first share is among them. */
    private fun telling(watched: Set<WatchShare>) =
        Told(shares = watched, firstShares = watched.filter { firstShareOf(it.sharer) == it.number }.mapTo(mutableSetOf()) { it.sharer })

    private inline fun update(block: () -> Unit) {
        synchronized(lock) {
            block()
            publish()
        }
    }

    private fun publish() {
        val now = clock()
        val watched = watchedShares()
        _outcome.value = Outcome(
            watchedShares = shares.filterValues { it in watched }.keys +
                remoteShareKeys.filter { memberIdOf(it) in withoutDevice && it !in stoppedWithoutDevice },
            viewers = buildMap {
                shares.forEach { (key, share) ->
                    val isFirst = firstShareOf(share.sharer) == share.number
                    put(key, viewers.viewersOf(share, isFirst = isFirst, isWatchedHere = share in watched, now = now))
                }
                ownSharerId?.let { put(it, viewers.viewersOf(ownDevice, isWatchedHere = false, now = now)) }
            },
        )
        // An older app's view changes as shares come and go too, not only with what we watch.
        if (telling(watched) != told) scheduleTelling()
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
                val watched = watchedShares()
                val now = telling(watched)
                if (now == told) return@launch
                told = now
                encode(watched) to remoteDevices()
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
                encode(watchedShares()) to recipients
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

    private fun encode(watched: Set<WatchShare>) = WatchingCodec.encode(roomId, ownDevice.deviceId, watched, ::firstShareOf)

    /** What we last told, see [telling]. */
    private data class Told(val shares: Set<WatchShare>, val firstShares: Set<WatchDevice>)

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
