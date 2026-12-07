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
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** Lattice: opt-in watching of each of the shares one member runs at once (spec-multistream §2, §3). */
@OptIn(ExperimentalCoroutinesApi::class)
class WatchCoordinatorSharesTest {
    private val room = "!room:example.org"
    private val me = WatchDevice("@me:example.org", "MYDEVICE")
    private val ada = WatchDevice("@ada:example.org", "ADADEVICE")
    private val ben = WatchDevice("@ben:example.org", "BENDEVICE")
    private val cleo = WatchDevice("@cleo:example.org", "CLEODEVICE")

    private val adaFirst = "m-ADADEVICE"
    private val adaSecond = "m-ADADEVICE#2"
    private val adaThird = "m-ADADEVICE#3"

    private val sent = mutableListOf<WatchingMessage>()

    private fun TestScope.aCoordinator(isAutomatic: Boolean = false) = WatchCoordinator(
        roomId = room,
        ownDevice = me,
        scope = backgroundScope,
        clock = { testScheduler.currentTime },
        isAutomatic = isAutomatic,
        send = { contentJson, _ -> sent += WatchingCodec.decode(contentJson, room)!! },
    )

    private fun members(vararg devices: WatchDevice) = devices.associateBy { "m-${it.deviceId}" }

    /** Three people: nothing is watched by itself. */
    private fun TestScope.aCallWithAdaSharingTwo(isAutomatic: Boolean = false) = aCoordinator(isAutomatic).apply {
        setMembers(members(me, ada, ben))
        setShares(setOf(adaFirst, adaSecond), ownSharerId = null)
        advanceTimeBy(2_000)
        sent.clear()
    }

    @Test
    fun `each share of one person is watched on its own`() = runTest {
        val coordinator = aCallWithAdaSharingTwo()
        assertThat(coordinator.outcome.value.watchedShares).isEmpty()

        coordinator.watch(adaSecond)

        assertThat(coordinator.outcome.value.watchedShares).containsExactly(adaSecond)
        coordinator.watch(adaFirst)
        assertThat(coordinator.outcome.value.watchedShares).containsExactly(adaFirst, adaSecond)
    }

    @Test
    fun `stopping one of two leaves the other watched`() = runTest {
        val coordinator = aCallWithAdaSharingTwo(isAutomatic = true)
        assertThat(coordinator.outcome.value.watchedShares).containsExactly(adaFirst, adaSecond)

        coordinator.stopWatching(adaFirst)

        assertThat(coordinator.outcome.value.watchedShares).containsExactly(adaSecond)
        // The automatic rules leave the stopped one alone.
        coordinator.setAutomatic(false)
        coordinator.setAutomatic(true)
        assertThat(coordinator.outcome.value.watchedShares).containsExactly(adaSecond)
    }

    @Test
    fun `one share ending leaves the other as it is`() = runTest {
        val coordinator = aCallWithAdaSharingTwo()
        coordinator.watch(adaFirst)
        coordinator.watch(adaSecond)

        coordinator.setShares(setOf(adaSecond), ownSharerId = null)

        assertThat(coordinator.outcome.value.watchedShares).containsExactly(adaSecond)
        assertThat(coordinator.outcome.value.viewers.keys).containsExactly(adaSecond)
    }

    @Test
    fun `the message names every share watched, and a device in watching only for its first share`() = runTest {
        val coordinator = aCallWithAdaSharingTwo()

        coordinator.watch(adaSecond)
        advanceTimeBy(WatchCoordinator.TELL_DELAY_MS + 1)

        assertThat(sent.single().shares).containsExactly(WatchShare(ada, 2))
        assertThat(sent.single().watching).isEmpty()

        coordinator.watch(adaFirst)
        advanceTimeBy(WatchCoordinator.TELL_DELAY_MS + 1)

        assertThat(sent.last().shares).containsExactly(WatchShare(ada, 1), WatchShare(ada, 2))
        assertThat(sent.last().watching).containsExactly(ada)
    }

    @Test
    fun `an older app is told again when the share it shows changes, though we watch the same`() = runTest {
        val coordinator = aCallWithAdaSharingTwo()
        coordinator.watch(adaSecond)
        advanceTimeBy(WatchCoordinator.TELL_DELAY_MS + 1)
        sent.clear()

        // Share 1 ends: share 2, which we watch, is now the one an older app shows of Ada.
        coordinator.setShares(setOf(adaSecond), ownSharerId = null)
        advanceTimeBy(WatchCoordinator.TELL_DELAY_MS + 1)

        assertThat(sent.single().shares).containsExactly(WatchShare(ada, 2))
        assertThat(sent.single().watching).containsExactly(ada)
    }

    @Test
    fun `a share restarting within the minute keeps its own choice, not another share's`() = runTest {
        val coordinator = aCallWithAdaSharingTwo()
        coordinator.watch(adaSecond)

        coordinator.setShares(setOf(adaFirst), ownSharerId = null)
        advanceTimeBy(WatchIntents.GRACE_MS - 1)
        coordinator.setShares(setOf(adaFirst, adaSecond, adaThird), ownSharerId = null)

        // Share 2 was watched and is again; share 3 was never seen, and share 1 was not watched.
        assertThat(coordinator.outcome.value.watchedShares).containsExactly(adaSecond)
    }

    @Test
    fun `a sharer who leaves is forgotten with all their shares`() = runTest {
        val coordinator = aCallWithAdaSharingTwo(isAutomatic = true)
        coordinator.stopWatching(adaFirst)
        coordinator.stopWatching(adaSecond)

        coordinator.setMembers(members(me, ben))
        coordinator.setShares(emptySet(), ownSharerId = null)
        coordinator.setMembers(members(me, ada, ben))
        coordinator.setShares(setOf(adaFirst, adaSecond), ownSharerId = null)

        assertThat(coordinator.outcome.value.watchedShares).containsExactly(adaFirst, adaSecond)
    }

    @Test
    fun `one to one, every share of the other person is watched as it appears`() = runTest {
        val coordinator = aCoordinator()
        coordinator.setMembers(members(me, ada))

        coordinator.setShares(setOf(adaFirst, adaSecond), ownSharerId = null)

        assertThat(coordinator.outcome.value.watchedShares).containsExactly(adaFirst, adaSecond)
    }

    @Test
    fun `who sees each share is counted on its own`() = runTest {
        val coordinator = aCoordinator()
        coordinator.setMembers(members(me, ada, ben, cleo))
        coordinator.setShares(setOf(adaFirst, adaSecond), ownSharerId = null)
        coordinator.receive(ada.userId, WatchingCodec.encode(room, ada.deviceId, emptySet()) { 1 }, isEncrypted = true)

        // Ben, of this round, watches share 2; Cleo, on an older app, the share she shows of Ada, her first.
        coordinator.receive(ben.userId, WatchingCodec.encode(room, ben.deviceId, setOf(WatchShare(ada, 2))) { 1 }, isEncrypted = true)
        coordinator.receive(cleo.userId, WatchingCodec.encode(room, cleo.deviceId, setOf(ada)), isEncrypted = true)

        val viewers = coordinator.outcome.value.viewers
        assertThat(viewers[adaFirst]).containsExactly(WatchViewer(cleo.userId, isOlderApp = false))
        assertThat(viewers[adaSecond]).containsExactly(WatchViewer(ben.userId, isOlderApp = false))

        coordinator.watch(adaSecond)
        assertThat(coordinator.outcome.value.viewers[adaSecond]).containsExactly(
            WatchViewer(ben.userId, isOlderApp = false),
            WatchViewer(me.userId, isOlderApp = false),
        )
        assertThat(coordinator.outcome.value.viewers[adaFirst]).containsExactly(WatchViewer(cleo.userId, isOlderApp = false))
    }

    @Test
    fun `a silent older app is counted for every share`() = runTest {
        val coordinator = aCoordinator()
        coordinator.setMembers(members(me, ada, ben))
        coordinator.setShares(setOf(adaFirst, adaSecond), ownSharerId = null)
        coordinator.receive(ada.userId, WatchingCodec.encode(room, ada.deviceId, emptySet()) { 1 }, isEncrypted = true)

        advanceTimeBy(WatchViewers.OLDER_APP_MS + 1)

        val olderApp = WatchViewer(ben.userId, isOlderApp = true)
        assertThat(coordinator.outcome.value.viewers[adaFirst]).containsExactly(olderApp)
        assertThat(coordinator.outcome.value.viewers[adaSecond]).containsExactly(olderApp)
    }

    @Test
    fun `each share of a sharer without a device is received as before, and stopped on its own`() = runTest {
        val coordinator = aCoordinator()
        coordinator.setMembers(members(me, ben), withoutDevice = setOf("m-unattested"))
        coordinator.setShares(setOf("m-unattested", "m-unattested#2"), ownSharerId = null)
        assertThat(coordinator.outcome.value.watchedShares).containsExactly("m-unattested", "m-unattested#2")

        coordinator.stopWatching("m-unattested#2")

        assertThat(coordinator.outcome.value.watchedShares).containsExactly("m-unattested")
    }
}
