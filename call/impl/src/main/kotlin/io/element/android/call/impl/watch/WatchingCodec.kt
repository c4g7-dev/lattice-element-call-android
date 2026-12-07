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
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** Lattice: a device of the call, by its user and its device id, as the watching messages name sharers and watchers. */
internal data class WatchDevice(val userId: String, val deviceId: String)

/** Lattice: what one watcher says it receives, the whole of it: the shares named by their sharer's device. */
internal data class WatchingMessage(val deviceId: String, val watching: Set<WatchDevice>)

/**
 * Lattice: the `io.intercom.watching` to-device message, version 1 (spec-watching §1): the complete set of shares a device
 * receives, sent encrypted to the devices of the call's members. Element Call on the desktop reads and writes the same.
 */
internal object WatchingCodec {
    const val EVENT_TYPE = "io.intercom.watching"
    const val VERSION = 1

    /** The most shares one message names; a receiver ignores the entries past it. */
    const val MAX_ENTRIES = 32

    /** The longest user or device id a receiver takes. */
    const val MAX_ID_LENGTH = 255

    private val json = Json { ignoreUnknownKeys = true }

    /** Our own state for [roomId], from our device [deviceId]: at most [MAX_ENTRIES] shares, in a stable order. */
    fun encode(roomId: String, deviceId: String, watching: Collection<WatchDevice>): String = buildJsonObject {
        put("v", VERSION)
        put("room_id", roomId)
        put("device_id", deviceId)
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
    }.toString()

    /**
     * The message, or null when it is not one for the call in [roomId]: not JSON, not an object, `v` not the number 1, another
     * room, or no device id of 1 to 255 characters. The watching array's entries past [MAX_ENTRIES] are ignored, and an entry
     * that does not name a user and a device is skipped rather than fatal. Whether it came encrypted the caller checks.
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
            .mapNotNullTo(mutableSetOf()) { entry ->
                val shared = entry as? JsonObject ?: return@mapNotNullTo null
                val userId = shared.string("user_id")?.takeIf { it.startsWith("@") && it.isValidId() } ?: return@mapNotNullTo null
                val sharedDeviceId = shared.string("device_id")?.takeIf { it.isValidId() } ?: return@mapNotNullTo null
                WatchDevice(userId, sharedDeviceId)
            }
        return WatchingMessage(deviceId = deviceId, watching = watching)
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun String.isValidId() = length in 1..MAX_ID_LENGTH && '\u0000' !in this
}
