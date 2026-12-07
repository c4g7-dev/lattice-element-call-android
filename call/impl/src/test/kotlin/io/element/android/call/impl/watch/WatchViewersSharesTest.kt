/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.watch

import com.google.common.truth.Truth.assertThat
import io.element.android.call.impl.watch.WatchViewers.Companion.KEEP_MS
import io.element.android.call.impl.watch.WatchViewers.Companion.OLDER_APP_MS
import org.junit.Test

/** Lattice: who sees each of the shares one device runs at once (spec-multistream §2, §3). */
class WatchViewersSharesTest {
    private val me = WatchDevice("@me:example.org", "MYDEVICE")
    private val ada = WatchDevice("@ada:example.org", "ADADEVICE")
    private val ben = WatchDevice("@ben:example.org", "BENDEVICE")
    private val benLaptop = WatchDevice("@ben:example.org", "BENLAPTOP")
    private val cleo = WatchDevice("@cleo:example.org", "CLEODEVICE")
    private val viewers = WatchViewers(ownDevice = me, joinedAt = 0)

    private val adaFirst = WatchShare(ada, 1)
    private val adaSecond = WatchShare(ada, 2)
    private val benViewer = WatchViewer("@ben:example.org", isOlderApp = false)

    @Test
    fun `a watcher that names its shares counts for those only`() {
        viewers.setMembers(setOf(me, ada, ben), now = 0)
        viewers.receive(ben, watching = emptySet(), now = 0, shares = setOf(adaSecond))

        assertThat(viewers.viewersOf(adaFirst, isFirst = true, isWatchedHere = false, now = 0)).isEmpty()
        assertThat(viewers.viewersOf(adaSecond, isFirst = false, isWatchedHere = false, now = 0)).containsExactly(benViewer)
    }

    @Test
    fun `beside shares, watching is not read`() {
        viewers.setMembers(setOf(me, ada, ben), now = 0)
        viewers.receive(ben, watching = setOf(ada), now = 0, shares = emptySet())

        assertThat(viewers.viewersOf(adaFirst, isFirst = true, isWatchedHere = false, now = 0)).isEmpty()
    }

    @Test
    fun `an older app that speaks counts for the first running share only`() {
        viewers.setMembers(setOf(me, ada, ben), now = 0)
        viewers.receive(ben, watching = setOf(ada), now = 0)

        assertThat(viewers.viewersOf(adaFirst, isFirst = true, isWatchedHere = false, now = 0)).containsExactly(benViewer)
        assertThat(viewers.viewersOf(adaSecond, isFirst = false, isWatchedHere = false, now = 0)).isEmpty()
    }

    @Test
    fun `an older app's entry follows the first share as shares come and go`() {
        viewers.setMembers(setOf(me, ada, ben), now = 0)
        viewers.receive(ben, watching = setOf(ada), now = 0)

        // Share 1 ended: share 2 is now the one an older app shows, counted when the count is made.
        assertThat(viewers.viewersOf(adaSecond, isFirst = true, isWatchedHere = false, now = 1)).containsExactly(benViewer)
    }

    @Test
    fun `a silent older app sees every share`() {
        viewers.setMembers(setOf(me, ada, ben), now = 0)
        viewers.receive(ada, watching = emptySet(), now = 0, shares = emptySet())

        val olderApp = WatchViewer("@ben:example.org", isOlderApp = true)
        assertThat(viewers.viewersOf(adaFirst, isFirst = true, isWatchedHere = false, now = OLDER_APP_MS)).containsExactly(olderApp)
        assertThat(viewers.viewersOf(adaSecond, isFirst = false, isWatchedHere = false, now = OLDER_APP_MS)).containsExactly(olderApp)
        assertThat(viewers.viewersOf(WatchShare(ada, 3), isFirst = false, isWatchedHere = false, now = OLDER_APP_MS)).containsExactly(olderApp)
    }

    @Test
    fun `we count for each share we watch, on its own`() {
        viewers.setMembers(setOf(me, ada), now = 0)
        viewers.receive(ada, watching = emptySet(), now = 0, shares = emptySet())

        assertThat(viewers.viewersOf(adaSecond, isFirst = false, isWatchedHere = true, now = 0))
            .containsExactly(WatchViewer("@me:example.org", isOlderApp = false))
        assertThat(viewers.viewersOf(adaFirst, isFirst = true, isWatchedHere = false, now = 0)).isEmpty()
    }

    @Test
    fun `a person counts once per share, whichever of their devices watches it`() {
        viewers.setMembers(setOf(me, ada, ben, benLaptop, cleo), now = 0)
        viewers.receive(ben, watching = emptySet(), now = 0, shares = setOf(adaFirst))
        viewers.receive(benLaptop, watching = emptySet(), now = 0, shares = setOf(adaFirst, adaSecond))
        viewers.receive(cleo, watching = setOf(ada), now = 0)

        assertThat(viewers.viewersOf(adaFirst, isFirst = true, isWatchedHere = false, now = 0))
            .containsExactly(benViewer, WatchViewer("@cleo:example.org", isOlderApp = false))
            .inOrder()
        assertThat(viewers.viewersOf(adaSecond, isFirst = false, isWatchedHere = false, now = 0)).containsExactly(benViewer)
    }

    @Test
    fun `a message before its sender's membership keeps its shares`() {
        viewers.setMembers(setOf(me, ada), now = 0)
        viewers.receive(ben, watching = emptySet(), now = 0, shares = setOf(adaSecond))
        viewers.setMembers(setOf(me, ada, ben), now = KEEP_MS - 1)

        assertThat(viewers.viewersOf(adaSecond, isFirst = false, isWatchedHere = false, now = KEEP_MS)).containsExactly(benViewer)
    }

    @Test
    fun `the first share as before is share 1 and first`() {
        viewers.setMembers(setOf(me, ada, ben), now = 0)
        viewers.receive(ben, watching = emptySet(), now = 0, shares = setOf(adaFirst))

        assertThat(viewers.viewersOf(ada, isWatchedHere = false, now = 0)).containsExactly(benViewer)
    }
}
