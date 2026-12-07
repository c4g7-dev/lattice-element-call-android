/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.watch

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WatchCoordinatorTest {
    private val room = "!room:example.org"
    private val me = WatchDevice("@me:example.org", "MYDEVICE")
    private val myTablet = WatchDevice("@me:example.org", "MYTABLET")
    private val ada = WatchDevice("@ada:example.org", "ADADEVICE")
    private val ben = WatchDevice("@ben:example.org", "BENDEVICE")
    private val cleo = WatchDevice("@cleo:example.org", "CLEODEVICE")

    private data class Sent(val watching: Set<WatchDevice>, val recipients: Set<WatchDevice>)

    private val sent = mutableListOf<Sent>()

    private fun TestScope.aCoordinator(isAutomatic: Boolean = false) = WatchCoordinator(
        roomId = room,
        ownDevice = me,
        scope = backgroundScope,
        clock = { testScheduler.currentTime },
        isAutomatic = isAutomatic,
        send = { contentJson, recipients ->
            val message = WatchingCodec.decode(contentJson, room)!!
            assertThat(message.deviceId).isEqualTo(me.deviceId)
            sent += Sent(message.watching, recipients.toSet())
        },
    )

    private fun members(vararg devices: WatchDevice) = devices.associateBy { "m-${it.deviceId}" }

    private fun memberId(device: WatchDevice) = "m-${device.deviceId}"

    private fun WatchCoordinator.receiveFrom(sender: WatchDevice, vararg watching: WatchDevice, isEncrypted: Boolean = true) =
        receive(sender.userId, WatchingCodec.encode(room, sender.deviceId, watching.toSet()), isEncrypted)

    @Test
    fun `on our join every other device is told our state within a second, in one message, even when empty`() = runTest {
        val coordinator = aCoordinator()

        coordinator.setMembers(members(me, ada, ben, myTablet))
        advanceTimeBy(WatchCoordinator.INTRODUCTION_DELAY_MS - 1)
        runCurrent()
        assertThat(sent).isEmpty()
        advanceTimeBy(2)

        assertThat(sent).hasSize(1)
        assertThat(sent.single().watching).isEmpty()
        // Our own other devices too, never this one.
        assertThat(sent.single().recipients).containsExactly(ada, ben, myTablet)
    }

    @Test
    fun `devices that appear later are told our state, and only they`() = runTest {
        val coordinator = aCoordinator()
        coordinator.setMembers(members(me, ada, ben))
        coordinator.setShares(setOf(memberId(ada)), ownSharerId = null)
        coordinator.watch(memberId(ada))
        advanceTimeBy(2_000)
        sent.clear()

        coordinator.setMembers(members(me, ada, ben, cleo))
        advanceTimeBy(WatchCoordinator.INTRODUCTION_DELAY_MS + 1)

        assertThat(sent).hasSize(1)
        assertThat(sent.single().recipients).containsExactly(cleo)
        assertThat(sent.single().watching).containsExactly(ada)
    }

    @Test
    fun `nothing is sent when a device leaves`() = runTest {
        val coordinator = aCoordinator()
        coordinator.setMembers(members(me, ada, ben))
        advanceTimeBy(2_000)
        sent.clear()

        coordinator.setMembers(members(me, ada))
        advanceTimeBy(5_000)

        assertThat(sent).isEmpty()
    }

    @Test
    fun `changes go to every other device 250 ms after the first, several in one message`() = runTest {
        val coordinator = aCoordinator()
        coordinator.setMembers(members(me, ada, ben, cleo))
        coordinator.setShares(setOf(memberId(ada), memberId(ben)), ownSharerId = null)
        advanceTimeBy(2_000)
        sent.clear()

        coordinator.watch(memberId(ada))
        advanceTimeBy(100)
        coordinator.watch(memberId(ben))
        advanceTimeBy(WatchCoordinator.TELL_DELAY_MS - 100 - 1)
        runCurrent()
        assertThat(sent).isEmpty()
        advanceTimeBy(2)

        assertThat(sent).hasSize(1)
        assertThat(sent.single().watching).containsExactly(ada, ben)
        assertThat(sent.single().recipients).containsExactly(ada, ben, cleo)
    }

    @Test
    fun `a change undone before it is sent sends nothing`() = runTest {
        val coordinator = aCoordinator()
        coordinator.setMembers(members(me, ada, ben))
        coordinator.setShares(setOf(memberId(ada)), ownSharerId = null)
        advanceTimeBy(2_000)
        sent.clear()

        coordinator.watch(memberId(ada))
        coordinator.stopWatching(memberId(ada))
        advanceTimeBy(1_000)

        assertThat(sent).isEmpty()
    }

    @Test
    fun `three people, a share waits for Watch stream`() = runTest {
        val coordinator = aCoordinator()
        coordinator.setMembers(members(me, ada, ben))
        coordinator.setShares(setOf(memberId(ada)), ownSharerId = null)
        assertThat(coordinator.outcome.value.watchedShares).isEmpty()

        coordinator.watch(memberId(ada))
        assertThat(coordinator.outcome.value.watchedShares).containsExactly(memberId(ada))

        coordinator.stopWatching(memberId(ada))
        assertThat(coordinator.outcome.value.watchedShares).isEmpty()
    }

    @Test
    fun `one to one, a share is watched as it appears, also on a late join, our own other devices aside`() = runTest {
        val coordinator = aCoordinator()
        coordinator.setMembers(members(me, myTablet, ada))
        coordinator.setShares(setOf(memberId(ada)), ownSharerId = null)

        assertThat(coordinator.outcome.value.watchedShares).containsExactly(memberId(ada))
    }

    @Test
    fun `a third person joining changes nothing running`() = runTest {
        val coordinator = aCoordinator()
        coordinator.setMembers(members(me, ada))
        coordinator.setShares(setOf(memberId(ada)), ownSharerId = null)

        coordinator.setMembers(members(me, ada, ben))

        assertThat(coordinator.outcome.value.watchedShares).containsExactly(memberId(ada))
    }

    @Test
    fun `with the setting on a share is watched as it appears`() = runTest {
        val coordinator = aCoordinator(isAutomatic = true)
        coordinator.setMembers(members(me, ada, ben))
        coordinator.setShares(setOf(memberId(ada)), ownSharerId = null)

        assertThat(coordinator.outcome.value.watchedShares).containsExactly(memberId(ada))
    }

    @Test
    fun `turning the setting on watches what runs and was not stopped, off changes nothing`() = runTest {
        val coordinator = aCoordinator()
        coordinator.setMembers(members(me, ada, ben, cleo))
        coordinator.setShares(setOf(memberId(ada), memberId(ben)), ownSharerId = null)
        coordinator.watch(memberId(ben))
        coordinator.stopWatching(memberId(ben))

        coordinator.setAutomatic(true)
        assertThat(coordinator.outcome.value.watchedShares).containsExactly(memberId(ada))

        coordinator.setAutomatic(false)
        assertThat(coordinator.outcome.value.watchedShares).containsExactly(memberId(ada))
    }

    @Test
    fun `a share that restarts within a minute is watched again, one that ends is no longer told`() = runTest {
        val coordinator = aCoordinator()
        coordinator.setMembers(members(me, ada, ben))
        coordinator.setShares(setOf(memberId(ada)), ownSharerId = null)
        coordinator.watch(memberId(ada))
        advanceTimeBy(2_000)
        sent.clear()

        coordinator.setShares(emptySet(), ownSharerId = null)
        advanceTimeBy(1_000)
        assertThat(sent.single().watching).isEmpty()

        coordinator.setShares(setOf(memberId(ada)), ownSharerId = null)
        assertThat(coordinator.outcome.value.watchedShares).containsExactly(memberId(ada))
    }

    @Test
    fun `a share that restarts after a minute starts afresh`() = runTest {
        val coordinator = aCoordinator()
        coordinator.setMembers(members(me, ada, ben))
        coordinator.setShares(setOf(memberId(ada)), ownSharerId = null)
        coordinator.watch(memberId(ada))
        coordinator.setShares(emptySet(), ownSharerId = null)
        advanceTimeBy(WatchIntents.GRACE_MS)

        coordinator.setShares(setOf(memberId(ada)), ownSharerId = null)

        assertThat(coordinator.outcome.value.watchedShares).isEmpty()
    }

    @Test
    fun `a sharer who leaves is forgotten, Stop watching does not outlive them`() = runTest {
        val coordinator = aCoordinator(isAutomatic = true)
        coordinator.setMembers(members(me, ada, ben))
        coordinator.setShares(setOf(memberId(ada)), ownSharerId = null)
        coordinator.stopWatching(memberId(ada))

        // Ada drops out with her share, and is back at once.
        coordinator.setMembers(members(me, ben))
        coordinator.setShares(emptySet(), ownSharerId = null)
        coordinator.setMembers(members(me, ada, ben))
        coordinator.setShares(setOf(memberId(ada)), ownSharerId = null)

        assertThat(coordinator.outcome.value.watchedShares).containsExactly(memberId(ada))
    }

    @Test
    fun `a share whose member is not known yet waits for it`() = runTest {
        val coordinator = aCoordinator()
        coordinator.setMembers(members(me, ben))
        coordinator.setShares(setOf(memberId(ada)), ownSharerId = null)
        assertThat(coordinator.outcome.value.viewers).isEmpty()

        coordinator.setMembers(members(me, ada, ben))

        assertThat(coordinator.outcome.value.viewers.keys).containsExactly(memberId(ada))
    }

    @Test
    fun `a share whose sharer has no device anything vouches for is received as before, and counts nobody`() = runTest {
        val coordinator = aCoordinator()
        coordinator.setMembers(members(me, ben), withoutDevice = setOf("m-unattested"))
        coordinator.setShares(setOf("m-unattested"), ownSharerId = null)

        assertThat(coordinator.outcome.value.watchedShares).containsExactly("m-unattested")
        assertThat(coordinator.outcome.value.viewers).doesNotContainKey("m-unattested")
        // Nothing to tell anyone about it.
        advanceTimeBy(2_000)
        assertThat(sent.single().watching).isEmpty()

        // Stop watching works on it all the same, here only.
        coordinator.stopWatching("m-unattested")
        assertThat(coordinator.outcome.value.watchedShares).isEmpty()
        coordinator.watch("m-unattested")
        assertThat(coordinator.outcome.value.watchedShares).containsExactly("m-unattested")
        advanceTimeBy(2_000)
        assertThat(sent).hasSize(1)
    }

    @Test
    fun `who watches a share comes from the messages received`() = runTest {
        val coordinator = aCoordinator()
        coordinator.setMembers(members(me, ada, ben, cleo))
        coordinator.setShares(setOf(memberId(ada)), ownSharerId = null)
        coordinator.receiveFrom(ada)
        coordinator.receiveFrom(cleo)

        coordinator.receiveFrom(ben, ada)
        assertThat(coordinator.outcome.value.viewers[memberId(ada)]).containsExactly(WatchViewer(ben.userId, isOlderApp = false))

        coordinator.watch(memberId(ada))
        assertThat(coordinator.outcome.value.viewers[memberId(ada)]).containsExactly(
            WatchViewer(ben.userId, isOlderApp = false),
            WatchViewer(me.userId, isOlderApp = false),
        )
    }

    @Test
    fun `a message that did not come encrypted is dropped`() = runTest {
        val coordinator = aCoordinator()
        coordinator.setMembers(members(me, ada, ben))
        coordinator.setShares(setOf(memberId(ada)), ownSharerId = null)
        coordinator.receiveFrom(ada)

        coordinator.receiveFrom(ben, ada, isEncrypted = false)

        assertThat(coordinator.outcome.value.viewers[memberId(ada)]).isEmpty()
        // Nor does it make Ben speak the protocol: ten seconds on he is an older app.
        advanceTimeBy(WatchViewers.OLDER_APP_MS + 1)
        assertThat(coordinator.outcome.value.viewers[memberId(ada)]).containsExactly(WatchViewer(ben.userId, isOlderApp = true))
    }

    @Test
    fun `a message for another room, or junk, is dropped`() = runTest {
        val coordinator = aCoordinator()
        coordinator.setMembers(members(me, ada, ben))
        coordinator.setShares(setOf(memberId(ada)), ownSharerId = null)
        coordinator.receiveFrom(ada)

        coordinator.receive(ben.userId, WatchingCodec.encode("!other:example.org", ben.deviceId, setOf(ada)), isEncrypted = true)
        coordinator.receive(ben.userId, "{\"v\":1", isEncrypted = true)

        assertThat(coordinator.outcome.value.viewers[memberId(ada)]).isEmpty()
    }

    @Test
    fun `a client can only announce its own watching`() = runTest {
        val coordinator = aCoordinator()
        coordinator.setMembers(members(me, ada, ben))
        coordinator.setShares(setOf(memberId(ada)), ownSharerId = null)
        coordinator.receiveFrom(ada)
        coordinator.receiveFrom(ben)

        // Eve, outside the call, names Ben's device; Ada names Ben's device as her own.
        coordinator.receive("@eve:example.org", WatchingCodec.encode(room, ben.deviceId, setOf(ada)), isEncrypted = true)
        coordinator.receive(ada.userId, WatchingCodec.encode(room, ben.deviceId, setOf(ada)), isEncrypted = true)

        assertThat(coordinator.outcome.value.viewers[memberId(ada)]).isEmpty()
    }

    @Test
    fun `a device silent for ten seconds becomes an older app by itself`() = runTest {
        val coordinator = aCoordinator()
        coordinator.setMembers(members(me, ada, ben))
        coordinator.setShares(setOf(memberId(ada)), ownSharerId = null)
        coordinator.receiveFrom(ada)

        advanceTimeBy(WatchViewers.OLDER_APP_MS - 1)
        runCurrent()
        assertThat(coordinator.outcome.value.viewers[memberId(ada)]).isEmpty()
        advanceTimeBy(2)

        assertThat(coordinator.outcome.value.viewers[memberId(ada)]).containsExactly(WatchViewer(ben.userId, isOlderApp = true))
    }

    @Test
    fun `a message from a device whose membership comes later counts once it comes`() = runTest {
        val coordinator = aCoordinator()
        coordinator.setMembers(members(me, ada, cleo))
        coordinator.setShares(setOf(memberId(ada)), ownSharerId = null)
        coordinator.receiveFrom(ada)
        coordinator.receiveFrom(cleo)
        coordinator.receiveFrom(ben, ada)

        advanceTimeBy(5_000)
        coordinator.setMembers(members(me, ada, ben, cleo))

        assertThat(coordinator.outcome.value.viewers[memberId(ada)]).containsExactly(WatchViewer(ben.userId, isOlderApp = false))
    }

    @Test
    fun `our own share has viewers too, never ourselves`() = runTest {
        val coordinator = aCoordinator()
        coordinator.setMembers(members(me, myTablet, ada, ben))
        coordinator.setShares(emptySet(), ownSharerId = memberId(me))
        coordinator.receiveFrom(ada, me)
        coordinator.receiveFrom(myTablet, me)
        coordinator.receiveFrom(ben)

        assertThat(coordinator.outcome.value.viewers[memberId(me)]).containsExactly(WatchViewer(ada.userId, isOlderApp = false))
        // It is never watched or released.
        assertThat(coordinator.outcome.value.watchedShares).isEmpty()
    }

    @Test
    fun `a share counted per person, the sharer aside`() = runTest {
        val benLaptop = WatchDevice(ben.userId, "BENLAPTOP")
        val coordinator = aCoordinator()
        coordinator.setMembers(members(me, ada, ben, benLaptop))
        coordinator.setShares(setOf(memberId(ada)), ownSharerId = null)
        coordinator.receiveFrom(ada, ada)
        coordinator.receiveFrom(ben, ada)
        coordinator.receiveFrom(benLaptop, ada)

        assertThat(coordinator.outcome.value.viewers[memberId(ada)]).containsExactly(WatchViewer(ben.userId, isOlderApp = false))
    }
}
