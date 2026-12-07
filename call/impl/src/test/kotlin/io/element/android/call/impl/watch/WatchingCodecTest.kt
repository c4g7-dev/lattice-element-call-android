/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.watch

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class WatchingCodecTest {
    private val room = "!room:example.org"
    private val alice = WatchDevice("@alice:example.org", "ALICEDEVICE")
    private val bob = WatchDevice("@bob:example.org", "BOBDEVICE")

    @Test
    fun `what is encoded decodes to the same state`() {
        val json = WatchingCodec.encode(room, "SENDERDEVICE", setOf(bob, alice))

        assertThat(WatchingCodec.decode(json, room)).isEqualTo(WatchingMessage("SENDERDEVICE", setOf(alice, bob)))
    }

    @Test
    fun `the encoding is the spec's, in a stable order`() {
        assertThat(WatchingCodec.encode(room, "SENDERDEVICE", listOf(bob, alice))).isEqualTo(
            """{"v":1,"room_id":"!room:example.org","device_id":"SENDERDEVICE","watching":[""" +
                """{"user_id":"@alice:example.org","device_id":"ALICEDEVICE"},{"user_id":"@bob:example.org","device_id":"BOBDEVICE"}]}"""
        )
    }

    @Test
    fun `an empty state is sent as an empty list, which says the sender speaks the protocol`() {
        val json = WatchingCodec.encode(room, "SENDERDEVICE", emptySet())

        assertThat(json).contains(""""watching":[]""")
        assertThat(WatchingCodec.decode(json, room)).isEqualTo(WatchingMessage("SENDERDEVICE", emptySet()))
    }

    @Test
    fun `no more than 32 shares are sent`() {
        val many = (1..40).map { WatchDevice("@user$it:example.org", "DEVICE$it") }

        assertThat(WatchingCodec.decode(WatchingCodec.encode(room, "D", many), room)?.watching).hasSize(WatchingCodec.MAX_ENTRIES)
    }

    @Test
    fun `v must be the number 1, as the desktop reads it`() {
        assertThat(WatchingCodec.decode(message(v = "1"), room)).isNotNull()
        assertThat(WatchingCodec.decode(message(v = "1.0"), room)).isNotNull()
        assertThat(WatchingCodec.decode(message(v = "2"), room)).isNull()
        assertThat(WatchingCodec.decode(message(v = "1.5"), room)).isNull()
        assertThat(WatchingCodec.decode(message(v = "\"1\""), room)).isNull()
        assertThat(WatchingCodec.decode(message(v = "true"), room)).isNull()
        assertThat(WatchingCodec.decode(message(v = "null"), room)).isNull()
        assertThat(WatchingCodec.decode("""{"room_id":"$room","device_id":"D","watching":[]}""", room)).isNull()
    }

    @Test
    fun `a message for another room is dropped`() {
        assertThat(WatchingCodec.decode(message(roomId = "\"!other:example.org\""), room)).isNull()
        assertThat(WatchingCodec.decode(message(roomId = "42"), room)).isNull()
    }

    @Test
    fun `the sender's device must be a string of 1 to 255 characters`() {
        assertThat(WatchingCodec.decode(message(deviceId = "\"\""), room)).isNull()
        assertThat(WatchingCodec.decode(message(deviceId = "\"${"D".repeat(256)}\""), room)).isNull()
        assertThat(WatchingCodec.decode(message(deviceId = "7"), room)).isNull()
        assertThat(WatchingCodec.decode(message(deviceId = "\"D\\u0000E\""), room)).isNull()
        assertThat(WatchingCodec.decode(message(deviceId = "\"${"D".repeat(255)}\""), room)?.deviceId).hasLength(255)
    }

    @Test
    fun `watching must be an array`() {
        assertThat(WatchingCodec.decode(message(watching = "{}"), room)).isNull()
        assertThat(WatchingCodec.decode(message(watching = "null"), room)).isNull()
        assertThat(WatchingCodec.decode("""{"v":1,"room_id":"$room","device_id":"D"}""", room)).isNull()
    }

    @Test
    fun `junk is not a message`() {
        assertThat(WatchingCodec.decode("not json", room)).isNull()
        assertThat(WatchingCodec.decode("[1,2,3]", room)).isNull()
        assertThat(WatchingCodec.decode("\"a string\"", room)).isNull()
        assertThat(WatchingCodec.decode("", room)).isNull()
    }

    @Test
    fun `bad entries are skipped, not fatal, and duplicates count once`() {
        val entries = listOf(
            """{"user_id":"@alice:example.org","device_id":"ALICEDEVICE"}""",
            """{"user_id":"@alice:example.org","device_id":"ALICEDEVICE"}""",
            // No @, too long, not a string, an empty device, no device, not an object.
            """{"user_id":"alice:example.org","device_id":"X"}""",
            """{"user_id":"@${"a".repeat(255)}","device_id":"X"}""",
            """{"user_id":42,"device_id":"X"}""",
            """{"user_id":"@carol:example.org","device_id":""}""",
            """{"user_id":"@carol:example.org"}""",
            // A NUL in either id, as the desktop, whose keys it would break.
            """{"user_id":"@carol:example.org","device_id":"C\u0000D"}""",
            """{"user_id":"@carol\u0000:example.org","device_id":"CAROLDEVICE"}""",
            "\"@carol:example.org\"",
            "null",
            """{"user_id":"@bob:example.org","device_id":"BOBDEVICE","extra":true}""",
        )

        assertThat(WatchingCodec.decode(message(watching = entries.joinToString(prefix = "[", postfix = "]")), room)?.watching)
            .containsExactly(alice, bob)
    }

    @Test
    fun `entries past the 32nd are ignored, valid or not`() {
        val entries = (1..33).map { """{"user_id":"@user$it:example.org","device_id":"DEVICE$it"}""" }

        val watching = WatchingCodec.decode(message(watching = entries.joinToString(prefix = "[", postfix = "]")), room)?.watching

        assertThat(watching).hasSize(32)
        assertThat(watching).doesNotContain(WatchDevice("@user33:example.org", "DEVICE33"))
    }

    @Test
    fun `a bad entry still uses up one of the 32`() {
        val entries = List(32) { "null" } + """{"user_id":"@alice:example.org","device_id":"ALICEDEVICE"}"""

        assertThat(WatchingCodec.decode(message(watching = entries.joinToString(prefix = "[", postfix = "]")), room)?.watching).isEmpty()
    }

    @Test
    fun `fields nobody knows yet are ignored`() {
        val json = """{"v":1,"room_id":"$room","device_id":"D","watching":[],"since":12,"note":{"a":1}}"""

        assertThat(WatchingCodec.decode(json, room)).isEqualTo(WatchingMessage("D", emptySet()))
    }

    private fun message(
        v: String = "1",
        roomId: String = "\"$room\"",
        deviceId: String = "\"SENDERDEVICE\"",
        watching: String = "[]",
    ) = """{"v":$v,"room_id":$roomId,"device_id":$deviceId,"watching":$watching}"""
}
