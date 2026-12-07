/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.watch

import com.google.common.truth.Truth.assertThat
import io.element.android.call.impl.watch.WatchViewers.Companion.KEEP_MS
import io.element.android.call.impl.watch.WatchViewers.Companion.MAX_PENDING
import io.element.android.call.impl.watch.WatchViewers.Companion.OLDER_APP_MS
import org.junit.Test

class WatchViewersTest {
    private val me = WatchDevice("@me:example.org", "MYDEVICE")
    private val myTablet = WatchDevice("@me:example.org", "MYTABLET")
    private val ada = WatchDevice("@ada:example.org", "ADADEVICE")
    private val ben = WatchDevice("@ben:example.org", "BENDEVICE")
    private val benLaptop = WatchDevice("@ben:example.org", "BENLAPTOP")
    private val cleo = WatchDevice("@cleo:example.org", "CLEODEVICE")
    private val viewers = WatchViewers(ownDevice = me, joinedAt = 0)

    @Test
    fun `the devices that appear are the ones to tell, never our own`() {
        assertThat(viewers.setMembers(setOf(me, ada, ben), now = 0)).containsExactly(ada, ben)
        assertThat(viewers.setMembers(setOf(me, ada, ben, cleo), now = 10)).containsExactly(cleo)
        assertThat(viewers.setMembers(setOf(me, ada), now = 20)).isEmpty()
        // A device that left and came back appears again.
        assertThat(viewers.setMembers(setOf(me, ada, ben), now = 30)).containsExactly(ben)
    }

    @Test
    fun `a watcher that says it watches a share counts for it`() {
        viewers.setMembers(setOf(me, ada, ben), now = 0)
        viewers.receive(ben, setOf(ada), now = 0)

        assertThat(viewers.viewersOf(ada, isWatchedHere = false, now = 0)).containsExactly(WatchViewer("@ben:example.org", isOlderApp = false))
    }

    @Test
    fun `we count for a share we watch, without a message`() {
        viewers.setMembers(setOf(me, ada), now = 0)
        viewers.receive(ada, emptySet(), now = 0)

        assertThat(viewers.viewersOf(ada, isWatchedHere = true, now = 0)).containsExactly(WatchViewer("@me:example.org", isOlderApp = false))
        assertThat(viewers.viewersOf(ada, isWatchedHere = false, now = 0)).isEmpty()
    }

    @Test
    fun `a device silent for ten seconds is an older app, which sees every share`() {
        viewers.setMembers(setOf(me, ada, ben), now = 0)
        viewers.receive(ada, emptySet(), now = 0)

        assertThat(viewers.viewersOf(ada, isWatchedHere = false, now = OLDER_APP_MS - 1)).isEmpty()
        assertThat(viewers.viewersOf(ada, isWatchedHere = false, now = OLDER_APP_MS))
            .containsExactly(WatchViewer("@ben:example.org", isOlderApp = true))
        // Ours too, which no older app can tell from another share.
        assertThat(viewers.viewersOf(me, isWatchedHere = false, now = OLDER_APP_MS))
            .containsExactly(WatchViewer("@ben:example.org", isOlderApp = true))
    }

    @Test
    fun `an older app is counted from our join at the earliest`() {
        val joinedLate = WatchViewers(ownDevice = me, joinedAt = 5_000)
        joinedLate.setMembers(setOf(me, ben), now = 0)

        assertThat(joinedLate.viewersOf(me, isWatchedHere = false, now = OLDER_APP_MS)).isEmpty()
        assertThat(joinedLate.viewersOf(me, isWatchedHere = false, now = 5_000 + OLDER_APP_MS)).hasSize(1)
    }

    @Test
    fun `a device that has spoken is never an older app, whatever it watches`() {
        viewers.setMembers(setOf(me, ada, ben), now = 0)
        viewers.receive(ben, emptySet(), now = 1)

        assertThat(viewers.viewersOf(ada, isWatchedHere = false, now = OLDER_APP_MS * 10)).isEmpty()
    }

    @Test
    fun `a message after ten seconds takes a device off the older apps`() {
        viewers.setMembers(setOf(me, ada, ben), now = 0)
        assertThat(viewers.viewersOf(ada, isWatchedHere = false, now = OLDER_APP_MS)).hasSize(1)

        viewers.receive(ben, emptySet(), now = OLDER_APP_MS + 1)

        assertThat(viewers.viewersOf(ada, isWatchedHere = false, now = OLDER_APP_MS + 1)).isEmpty()
    }

    @Test
    fun `a person counts once, watching if any of their devices watches, else older app`() {
        viewers.setMembers(setOf(me, ada, ben, benLaptop), now = 0)
        viewers.receive(ada, emptySet(), now = 0)
        // Ben's laptop is an older app; his phone watches.
        viewers.receive(ben, setOf(ada), now = 0)

        assertThat(viewers.viewersOf(ada, isWatchedHere = false, now = OLDER_APP_MS))
            .containsExactly(WatchViewer("@ben:example.org", isOlderApp = false))

        // His phone stops: what is left is the laptop, which sees every share.
        viewers.receive(ben, emptySet(), now = OLDER_APP_MS)
        assertThat(viewers.viewersOf(ada, isWatchedHere = false, now = OLDER_APP_MS))
            .containsExactly(WatchViewer("@ben:example.org", isOlderApp = true))
    }

    @Test
    fun `the sharer's own devices never count for their share`() {
        val adaTablet = WatchDevice("@ada:example.org", "ADATABLET")
        viewers.setMembers(setOf(me, ada, adaTablet), now = 0)
        viewers.receive(ada, emptySet(), now = 0)
        viewers.receive(adaTablet, setOf(ada), now = 0)

        assertThat(viewers.viewersOf(ada, isWatchedHere = false, now = OLDER_APP_MS * 2)).isEmpty()
    }

    @Test
    fun `our own other devices count for us, never for our own share`() {
        viewers.setMembers(setOf(me, myTablet, ada), now = 0)
        viewers.receive(ada, emptySet(), now = 0)
        viewers.receive(myTablet, setOf(ada, me), now = 0)

        assertThat(viewers.viewersOf(ada, isWatchedHere = false, now = 0)).containsExactly(WatchViewer("@me:example.org", isOlderApp = false))
        assertThat(viewers.viewersOf(me, isWatchedHere = false, now = 0)).isEmpty()
    }

    @Test
    fun `a message that claims to be from us is ignored`() {
        viewers.setMembers(setOf(me, ada), now = 0)
        viewers.receive(ada, emptySet(), now = 0)
        viewers.receive(me, setOf(ada), now = 0)

        assertThat(viewers.viewersOf(ada, isWatchedHere = false, now = 0)).isEmpty()
    }

    @Test
    fun `the state is replaced, never merged`() {
        viewers.setMembers(setOf(me, ada, ben, cleo), now = 0)
        viewers.receive(cleo, setOf(ada, ben), now = 0)
        viewers.receive(cleo, setOf(ben), now = 1)

        assertThat(viewers.viewersOf(ada, isWatchedHere = false, now = 1)).isEmpty()
        assertThat(viewers.viewersOf(ben, isWatchedHere = false, now = 1)).containsExactly(WatchViewer("@cleo:example.org", isOlderApp = false))
    }

    @Test
    fun `a message from a device not in the call yet counts once its membership comes, within 30 seconds`() {
        viewers.setMembers(setOf(me, ada), now = 0)
        viewers.receive(ben, setOf(ada), now = 1_000)
        assertThat(viewers.viewersOf(ada, isWatchedHere = false, now = 1_000)).isEmpty()

        viewers.setMembers(setOf(me, ada, ben), now = 1_000 + KEEP_MS - 1)

        assertThat(viewers.viewersOf(ada, isWatchedHere = false, now = 1_000 + KEEP_MS - 1))
            .containsExactly(WatchViewer("@ben:example.org", isOlderApp = false))
    }

    @Test
    fun `a message from a device not in the call is dropped after 30 seconds`() {
        viewers.setMembers(setOf(me, ada), now = 0)
        viewers.receive(ben, setOf(ada), now = 1_000)

        viewers.setMembers(setOf(me, ada, ben), now = 1_000 + KEEP_MS)

        assertThat(viewers.viewersOf(ada, isWatchedHere = false, now = 1_000 + KEEP_MS)).isEmpty()
        // And having said nothing since it joined, it is an older app ten seconds later.
        assertThat(viewers.viewersOf(ada, isWatchedHere = false, now = 1_000 + KEEP_MS + OLDER_APP_MS))
            .containsExactly(WatchViewer("@ben:example.org", isOlderApp = true))
    }

    @Test
    fun `a forged watcher - a sender naming somebody else's device - never matches a member`() {
        viewers.setMembers(setOf(me, ada, ben), now = 0)
        viewers.receive(ada, emptySet(), now = 0)
        viewers.receive(ben, emptySet(), now = 0)
        // Eve is not in the call and claims Ben's device: the watcher is Eve's user with that device, which never joins.
        viewers.receive(WatchDevice("@eve:example.org", "BENDEVICE"), setOf(ada), now = 0)

        assertThat(viewers.viewersOf(ada, isWatchedHere = false, now = 1)).isEmpty()
    }

    @Test
    fun `at most 64 watchers wait for their membership, the oldest going first`() {
        viewers.setMembers(setOf(me, ada), now = 0)
        viewers.receive(ada, emptySet(), now = 0)
        val waiting = (0..MAX_PENDING).map { WatchDevice("@user$it:example.org", "DEVICE$it") }
        waiting.forEachIndexed { index, device -> viewers.receive(device, setOf(ada), now = index.toLong()) }

        viewers.setMembers(setOf(me, ada) + waiting, now = 100)

        val watching = viewers.viewersOf(ada, isWatchedHere = false, now = 100).map { it.userId }
        assertThat(watching).hasSize(MAX_PENDING)
        assertThat(watching).doesNotContain("@user0:example.org")
    }

    @Test
    fun `a member who leaves and comes back within 30 seconds counts again as before`() {
        viewers.setMembers(setOf(me, ada, ben), now = 0)
        viewers.receive(ada, emptySet(), now = 0)
        viewers.receive(ben, setOf(ada), now = 0)

        viewers.setMembers(setOf(me, ada), now = 1_000)
        assertThat(viewers.viewersOf(ada, isWatchedHere = false, now = 1_000)).isEmpty()

        viewers.setMembers(setOf(me, ada, ben), now = 1_000 + KEEP_MS - 1)
        assertThat(viewers.viewersOf(ada, isWatchedHere = false, now = 1_000 + KEEP_MS - 1))
            .containsExactly(WatchViewer("@ben:example.org", isOlderApp = false))
    }

    @Test
    fun `a silent member who comes back is given ten seconds again, as on the desktop`() {
        viewers.setMembers(setOf(me, ada, ben), now = 0)
        viewers.receive(ada, emptySet(), now = 0)
        viewers.setMembers(setOf(me, ada), now = OLDER_APP_MS * 2)

        viewers.setMembers(setOf(me, ada, ben), now = OLDER_APP_MS * 2 + 1_000)

        assertThat(viewers.viewersOf(ada, isWatchedHere = false, now = OLDER_APP_MS * 2 + 1_000)).isEmpty()
        assertThat(viewers.viewersOf(ada, isWatchedHere = false, now = OLDER_APP_MS * 3 + 1_000)).hasSize(1)
    }

    @Test
    fun `a member who comes back after 30 seconds starts afresh`() {
        viewers.setMembers(setOf(me, ada, ben), now = 0)
        viewers.receive(ada, emptySet(), now = 0)
        viewers.receive(ben, setOf(ada), now = 0)
        viewers.setMembers(setOf(me, ada), now = 1_000)

        viewers.setMembers(setOf(me, ada, ben), now = 1_000 + KEEP_MS)

        assertThat(viewers.viewersOf(ada, isWatchedHere = false, now = 1_000 + KEEP_MS)).isEmpty()
    }

    @Test
    fun `entries naming nobody in the call count for nothing`() {
        viewers.setMembers(setOf(me, ada, ben), now = 0)
        viewers.receive(ada, emptySet(), now = 0)
        viewers.receive(ben, setOf(WatchDevice("@ghost:example.org", "GHOST")), now = 0)

        assertThat(viewers.viewersOf(ada, isWatchedHere = false, now = 0)).isEmpty()
    }

    @Test
    fun `the people come sorted by user id`() {
        viewers.setMembers(setOf(me, ada, ben, cleo), now = 0)
        viewers.receive(ada, emptySet(), now = 0)
        viewers.receive(cleo, setOf(ada), now = 0)
        viewers.receive(ben, setOf(ada), now = 0)

        assertThat(viewers.viewersOf(ada, isWatchedHere = true, now = 0).map { it.userId })
            .containsExactly("@ben:example.org", "@cleo:example.org", "@me:example.org")
            .inOrder()
    }

    @Test
    fun `the next change is when the first silent device becomes an older app`() {
        viewers.setMembers(setOf(me, ada), now = 0)
        viewers.setMembers(setOf(me, ada, ben), now = 3_000)

        assertThat(viewers.nextChangeAt(now = 0)).isEqualTo(OLDER_APP_MS)
        assertThat(viewers.nextChangeAt(now = OLDER_APP_MS)).isEqualTo(3_000 + OLDER_APP_MS)
        viewers.receive(ben, emptySet(), now = OLDER_APP_MS)
        assertThat(viewers.nextChangeAt(now = OLDER_APP_MS)).isNull()
    }
}
