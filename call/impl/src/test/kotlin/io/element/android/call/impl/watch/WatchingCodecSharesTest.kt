/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.watch

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Lattice: the `shares` field of the watching message, one share among several of a device (spec-multistream §2). */
class WatchingCodecSharesTest {
    private val room = "!room:example.org"
    private val ada = WatchDevice("@ada:example.org", "ADADEVICE")
    private val bob = WatchDevice("@bob:example.org", "BOBDEVICE")

    @Test
    fun `every share watched goes in shares, and watching names a device only for its first share`() {
        // Ada runs 1 and 3, Bob only 2: Ada's first is 1, Bob's 2.
        val first = mapOf(ada to 1, bob to 2)
        val json = WatchingCodec.encode(room, "SENDERDEVICE", listOf(WatchShare(ada, 3), WatchShare(bob, 2), WatchShare(ada, 1)), first::get)

        assertThat(json).isEqualTo(
            """{"v":1,"room_id":"!room:example.org","device_id":"SENDERDEVICE",""" +
                """"watching":[{"user_id":"@ada:example.org","device_id":"ADADEVICE"},{"user_id":"@bob:example.org","device_id":"BOBDEVICE"}],""" +
                """"shares":[{"user_id":"@ada:example.org","device_id":"ADADEVICE","share":1},""" +
                """{"user_id":"@ada:example.org","device_id":"ADADEVICE","share":3},""" +
                """{"user_id":"@bob:example.org","device_id":"BOBDEVICE","share":2}]}"""
        )
    }

    @Test
    fun `watching only a second share tells an older app nothing of it`() {
        val json = WatchingCodec.encode(room, "D", listOf(WatchShare(ada, 2)), mapOf(ada to 1)::get)

        val message = WatchingCodec.decode(json, room)

        assertThat(message?.watching).isEmpty()
        assertThat(message?.shares).containsExactly(WatchShare(ada, 2))
    }

    @Test
    fun `a second share that is all its sharer runs is their first for an older app`() {
        val json = WatchingCodec.encode(room, "D", listOf(WatchShare(ada, 2)), mapOf(ada to 2)::get)

        assertThat(WatchingCodec.decode(json, room)?.watching).containsExactly(ada)
    }

    @Test
    fun `what is encoded decodes to the same shares`() {
        val watched = setOf(WatchShare(ada, 1), WatchShare(ada, 2), WatchShare(bob, 3))
        val json = WatchingCodec.encode(room, "SENDERDEVICE", watched, mapOf(ada to 1, bob to 1)::get)

        assertThat(WatchingCodec.decode(json, room)).isEqualTo(WatchingMessage("SENDERDEVICE", setOf(ada), watched))
    }

    @Test
    fun `nothing watched is sent as two empty lists`() {
        val json = WatchingCodec.encode(room, "D", emptySet()) { 1 }

        assertThat(json).isEqualTo("""{"v":1,"room_id":"!room:example.org","device_id":"D","watching":[],"shares":[]}""")
        assertThat(WatchingCodec.decode(json, room)).isEqualTo(WatchingMessage("D", emptySet(), emptySet()))
    }

    @Test
    fun `no more than 32 shares are sent`() {
        val many = (1..40).map { WatchShare(WatchDevice("@user$it:example.org", "DEVICE$it"), 1) }

        val message = WatchingCodec.decode(WatchingCodec.encode(room, "D", many) { 1 }, room)

        assertThat(message?.shares).hasSize(WatchingCodec.MAX_ENTRIES)
        assertThat(message?.watching).hasSize(WatchingCodec.MAX_ENTRIES)
    }

    @Test
    fun `a message from an older app has no shares`() {
        val json = WatchingCodec.encode(room, "D", listOf(ada))

        assertThat(json).doesNotContain("shares")
        assertThat(WatchingCodec.decode(json, room)).isEqualTo(WatchingMessage("D", setOf(ada), shares = null))
    }

    @Test
    fun `shares that is not an array is as if absent`() {
        for (shares in listOf("{}", "null", "1", "\"[]\"")) {
            assertThat(WatchingCodec.decode(message(shares = shares), room)).isEqualTo(WatchingMessage("D", emptySet(), shares = null))
        }
    }

    @Test
    fun `an empty shares is read, and watching then is not`() {
        val json = """{"v":1,"room_id":"$room","device_id":"D","watching":[${entry(ada)}],"shares":[]}"""

        assertThat(WatchingCodec.decode(json, room)?.shares).isEmpty()
    }

    @Test
    fun `watching is still required beside shares`() {
        val json = """{"v":1,"room_id":"$room","device_id":"D","shares":[${entry(ada, "1")}]}"""

        assertThat(WatchingCodec.decode(json, room)).isNull()
    }

    @Test
    fun `a share number is a whole number from 1 to 16, as the desktop reads it`() {
        val entries = listOf("1", "2.0", "16", "0", "17", "-1", "1.5", "\"2\"", "true", "null", "1e1").map { entry(ada, it) } +
            """{"user_id":"@bob:example.org","device_id":"BOBDEVICE"}"""

        assertThat(WatchingCodec.decode(message(shares = entries.joinToString(prefix = "[", postfix = "]")), room)?.shares)
            .containsExactly(WatchShare(ada, 1), WatchShare(ada, 2), WatchShare(ada, 16), WatchShare(ada, 10))
    }

    @Test
    fun `bad share entries are skipped, not fatal, and duplicates count once`() {
        val entries = listOf(
            entry(ada, "2"),
            entry(ada, "2"),
            """{"user_id":"ada:example.org","device_id":"ADADEVICE","share":1}""",
            """{"user_id":"@ada:example.org","device_id":"","share":1}""",
            """{"user_id":"@ada:example.org","device_id":"A\u0000B","share":1}""",
            "null",
            "\"@ada:example.org\"",
            entry(bob, "3"),
        )

        assertThat(WatchingCodec.decode(message(shares = entries.joinToString(prefix = "[", postfix = "]")), room)?.shares)
            .containsExactly(WatchShare(ada, 2), WatchShare(bob, 3))
    }

    @Test
    fun `share entries past the 32nd are ignored, a bad one using up its place`() {
        val entries = List(31) { "null" } + entry(ada, "1") + entry(bob, "1")

        assertThat(WatchingCodec.decode(message(shares = entries.joinToString(prefix = "[", postfix = "]")), room)?.shares)
            .containsExactly(WatchShare(ada, 1))
    }

    private fun entry(device: WatchDevice, share: String? = null) =
        """{"user_id":"${device.userId}","device_id":"${device.deviceId}"${share?.let { ",\"share\":$it" }.orEmpty()}}"""

    private fun message(shares: String) = """{"v":1,"room_id":"$room","device_id":"D","watching":[],"shares":$shares}"""
}
