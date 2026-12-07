/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.watch

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class WatchIntentsTest {
    private val ada = WatchDevice("@ada:example.org", "ADADEVICE")
    private val ben = WatchDevice("@ben:example.org", "BENDEVICE")
    private val intents = WatchIntents()

    @Test
    fun `a share is not watched until Watch stream`() {
        intents.shareAppeared(ada, now = 0, isAutomatic = false, isOneToOne = false)
        assertThat(intents.watched).isEmpty()

        intents.watch(ada)
        assertThat(intents.watched).containsExactly(ada)
    }

    @Test
    fun `with the setting on a share is watched as it starts`() {
        intents.shareAppeared(ada, now = 0, isAutomatic = true, isOneToOne = false)

        assertThat(intents.isWatched(ada)).isTrue()
    }

    @Test
    fun `one to one a share is watched whatever the setting`() {
        intents.shareAppeared(ada, now = 0, isAutomatic = false, isOneToOne = true)

        assertThat(intents.isWatched(ada)).isTrue()
    }

    @Test
    fun `Stop watching sticks when the setting is turned on later`() {
        intents.shareAppeared(ada, now = 0, isAutomatic = true, isOneToOne = false)
        intents.shareAppeared(ben, now = 0, isAutomatic = false, isOneToOne = false)
        intents.stop(ada)

        intents.automaticTurnedOn()

        assertThat(intents.watched).containsExactly(ben)
    }

    @Test
    fun `Watch stream after Stop watching watches again`() {
        intents.shareAppeared(ada, now = 0, isAutomatic = false, isOneToOne = false)
        intents.watch(ada)
        intents.stop(ada)
        intents.watch(ada)

        assertThat(intents.isWatched(ada)).isTrue()
    }

    @Test
    fun `a share that restarts within the grace is watched again if it was watched`() {
        intents.shareAppeared(ada, now = 0, isAutomatic = false, isOneToOne = false)
        intents.watch(ada)
        intents.shareEnded(ada, now = 1_000)
        assertThat(intents.watched).isEmpty()

        intents.shareAppeared(ada, now = 1_000 + WatchIntents.GRACE_MS - 1, isAutomatic = false, isOneToOne = false)

        assertThat(intents.isWatched(ada)).isTrue()
    }

    @Test
    fun `a share that restarts after the grace starts afresh`() {
        intents.shareAppeared(ada, now = 0, isAutomatic = false, isOneToOne = false)
        intents.watch(ada)
        intents.shareEnded(ada, now = 1_000)

        intents.shareAppeared(ada, now = 1_000 + WatchIntents.GRACE_MS, isAutomatic = false, isOneToOne = false)

        assertThat(intents.isWatched(ada)).isFalse()
    }

    @Test
    fun `a share stopped by hand that restarts within the grace stays stopped, even with the setting on`() {
        intents.shareAppeared(ada, now = 0, isAutomatic = true, isOneToOne = false)
        intents.stop(ada)
        intents.shareEnded(ada, now = 1_000)

        intents.shareAppeared(ada, now = 2_000, isAutomatic = true, isOneToOne = true)
        assertThat(intents.isWatched(ada)).isFalse()
        intents.automaticTurnedOn()
        assertThat(intents.isWatched(ada)).isFalse()
    }

    @Test
    fun `after the grace a share stopped before is watched by the automatic rules again`() {
        intents.shareAppeared(ada, now = 0, isAutomatic = true, isOneToOne = false)
        intents.stop(ada)
        intents.shareEnded(ada, now = 1_000)

        intents.shareAppeared(ada, now = 1_000 + WatchIntents.GRACE_MS, isAutomatic = true, isOneToOne = false)

        assertThat(intents.isWatched(ada)).isTrue()
    }

    @Test
    fun `a sharer who leaves is forgotten, grace included`() {
        intents.shareAppeared(ada, now = 0, isAutomatic = false, isOneToOne = false)
        intents.watch(ada)
        intents.shareEnded(ada, now = 1_000)
        intents.sharerLeft(ada)

        intents.shareAppeared(ada, now = 2_000, isAutomatic = false, isOneToOne = false)

        assertThat(intents.isWatched(ada)).isFalse()
    }

    @Test
    fun `turning the setting on watches the running shares not stopped by hand`() {
        intents.shareAppeared(ada, now = 0, isAutomatic = false, isOneToOne = false)
        intents.shareAppeared(ben, now = 0, isAutomatic = false, isOneToOne = false)

        intents.automaticTurnedOn()

        assertThat(intents.watched).containsExactly(ada, ben)
    }

    @Test
    fun `the same share appearing twice changes nothing`() {
        intents.shareAppeared(ada, now = 0, isAutomatic = false, isOneToOne = false)
        intents.stop(ada)

        intents.shareAppeared(ada, now = 0, isAutomatic = true, isOneToOne = true)

        assertThat(intents.isWatched(ada)).isFalse()
    }

    @Test
    fun `watching or stopping a share that is not running does nothing`() {
        intents.watch(ada)
        intents.stop(ben)

        assertThat(intents.watched).isEmpty()
    }
}
