/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.watch

import io.element.android.call.impl.util.runCatchingExceptions
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.math.floor

/** Lattice: a device of the call, by its user and its device id, as the watching messages name sharers and watchers. */
internal data class WatchDevice(val userId: String, val deviceId: String)

/**
 * Lattice: one screen share of a device, by its number among that device's shares (spec-multistream §1): 1 for the first, as
 * every share was before a device could run several, 2 and 3 for further ones.
 */
internal data class WatchShare(val sharer: WatchDevice, val number: Int)

/**
 * Lattice: what one watcher says it receives, the whole of it.
 *
 * @property deviceId the watcher's device; its user is the message's sender.
 * @property watching the devices whose first share it watches, as every version names them.
 * @property shares every share it watches, by number, from a sender that knows several shares of a device; null from an
 * older one, whose [watching] then each stand for that sharer's first share running when they are counted.
 */
internal data class WatchingMessage(
    val deviceId: String,
    val watching: Set<WatchDevice>,
    val shares: Set<WatchShare>? = null,
)

/**
 * Lattice: the `io.intercom.watching` to-device message, version 1 (spec-watching §1): the complete set of shares a device
 * receives, sent encrypted to the devices of the call's members. Element Call on the desktop reads and writes the same.
 *
 * Since a device can share several screens (spec-multistream §2) the message carries `shares` too, every share by its number;
 * `watching` still names a device for its first share only, which is what an older app shows of it.
 */
internal object WatchingCodec {
    const val EVENT_TYPE = "io.intercom.watching"
    const val VERSION = 1

    /** The most shares one message names; a receiver ignores the entries past it. */
    const val MAX_ENTRIES = 32

    /** The longest user or device id a receiver takes. */
    const val MAX_ID_LENGTH = 255

    /**
     * The highest share number a message may name. Only 1 to 3 exist; a higher one is kept and counts for nothing, so that a
     * later version can send more without a new message.
     */
    const val MAX_SHARE_NUMBER = 16

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * A state for [roomId] from our device [deviceId] as an app that knows one share per device writes it, without `shares`:
     * at most [MAX_ENTRIES] devices, in a stable order.
     */
    fun encode(roomId: String, deviceId: String, watching: Collection<WatchDevice>): String = buildJsonObject {
        putHeader(roomId, deviceId)
        putWatching(watching)
    }.toString()

    /**
     * Our own state for [roomId], from our device [deviceId]: in `shares` every share we watch, at most [MAX_ENTRIES], in a
     * stable order; in `watching` the devices among them whose first share ([firstShareOf], the lowest number running now)
     * we watch, for the apps that read nothing else.
     */
    fun encode(
        roomId: String,
        deviceId: String,
        watched: Collection<WatchShare>,
        firstShareOf: (WatchDevice) -> Int?,
    ): String {
        val shares = watched
            .sortedWith(compareBy({ it.sharer.userId }, { it.sharer.deviceId }, { it.number }))
            .take(MAX_ENTRIES)
        return buildJsonObject {
            putHeader(roomId, deviceId)
            putWatching(shares.filter { firstShareOf(it.sharer) == it.number }.map { it.sharer })
            putJsonArray("shares") {
                shares.forEach { share ->
                    add(
                        buildJsonObject {
                            put("user_id", share.sharer.userId)
                            put("device_id", share.sharer.deviceId)
                            put("share", share.number)
                        }
                    )
                }
            }
        }.toString()
    }

    private fun JsonObjectBuilder.putHeader(roomId: String, deviceId: String) {
        put("v", VERSION)
        put("room_id", roomId)
        put("device_id", deviceId)
    }

    private fun JsonObjectBuilder.putWatching(watching: Collection<WatchDevice>) {
        putJsonArray("watching") {
            watching
                .sortedWith(compareBy({ it.userId }, { it.deviceId }))
                .take(MAX_ENTRIES)
                .forEach { device ->
                    add(
                        buildJsonObject {
                            put("user_id", device.userId)
                            put("device_id", device.deviceId)
                        }
                    )
                }
        }
    }

    /**
     * The message, or null when it is not one for the call in [roomId]: not JSON, not an object, `v` not the number 1, another
     * room, no device id of 1 to 255 characters, or `watching` not an array. The watching array's entries past [MAX_ENTRIES]
     * are ignored, and an entry that does not name a user and a device is skipped rather than fatal. `shares` is read when it
     * is an array, the same way, an entry counting only with `share` a whole number from 1 to [MAX_SHARE_NUMBER]; anything
     * else there is as if it were absent. Whether it came encrypted the caller checks.
     *
     * Read exactly as Element Call on the desktop reads it (`src/state/watching/watchProtocol.ts`): `1.0` is the number 1 there
     * too, and an id with a NUL in it is none.
     */
    fun decode(contentJson: String, roomId: String): WatchingMessage? {
        val content = runCatchingExceptions { json.parseToJsonElement(contentJson) }.getOrNull() as? JsonObject ?: return null
        val version = content["v"] as? JsonPrimitive ?: return null
        if (version.isString || version.content.toDoubleOrNull() != VERSION.toDouble()) return null
        if (content.string("room_id") != roomId) return null
        val deviceId = content.string("device_id")?.takeIf { it.isValidId() } ?: return null
        val entries = content["watching"] as? JsonArray ?: return null
        val watching = entries
            .take(MAX_ENTRIES)
            .mapNotNullTo(mutableSetOf()) { entry -> (entry as? JsonObject)?.sharer() }
        val shares = (content["shares"] as? JsonArray)
            ?.take(MAX_ENTRIES)
            ?.mapNotNullTo(mutableSetOf()) { entry ->
                val shared = entry as? JsonObject ?: return@mapNotNullTo null
                val sharer = shared.sharer() ?: return@mapNotNullTo null
                val number = shared.shareNumber() ?: return@mapNotNullTo null
                WatchShare(sharer, number)
            }
        return WatchingMessage(deviceId = deviceId, watching = watching, shares = shares)
    }

    /** The user and device an entry names, or null when it does not name both. */
    private fun JsonObject.sharer(): WatchDevice? {
        val userId = string("user_id")?.takeIf { it.startsWith("@") && it.isValidId() } ?: return null
        val deviceId = string("device_id")?.takeIf { it.isValidId() } ?: return null
        return WatchDevice(userId, deviceId)
    }

    /** `share` as the desktop takes it, a number that is an integer from 1 to [MAX_SHARE_NUMBER]: `2.0` is 2, `"2"` is none. */
    private fun JsonObject.shareNumber(): Int? {
        val share = (this["share"] as? JsonPrimitive)?.takeIf { !it.isString } ?: return null
        val number = share.content.toDoubleOrNull()?.takeIf { it.isFinite() && it == floor(it) } ?: return null
        return number.takeIf { it >= 1 && it <= MAX_SHARE_NUMBER }?.toInt()
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun String.isValidId() = length in 1..MAX_ID_LENGTH && '\u0000' !in this
}
