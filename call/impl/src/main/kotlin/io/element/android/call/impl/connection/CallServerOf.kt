/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.connection

import io.element.android.call.api.rtc.MatrixRtcCallServer
import io.element.android.call.impl.util.runCatchingExceptions
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.URI

private const val HTTPS_PORT = 443
private const val HTTP_PORT = 80

/**
 * The call server of a room's RTC transports, as the homeserver lists them (MSC4143): of the first LiveKit transport with a
 * token service, which is the one a call publishes on, the SFU it names (`url`) or else the service's own host; without
 * such a transport, the first SFU named. Of an address only the host and port leave this function, never a path or a
 * query. Null where there is none.
 */
internal fun callServerOf(transportsJson: String): MatrixRtcCallServer? {
    val transports = runCatchingExceptions { Json.parseToJsonElement(transportsJson) as? JsonArray }.getOrNull() ?: return null
    val objects = transports.filterIsInstance<JsonObject>()
    val published = objects.firstNotNullOfOrNull { transport ->
        transport.stringOf("livekit_service_url")?.let(::serverOfUrl)?.let { service ->
            transport.stringOf("url")?.let(::serverOfUrl) ?: service
        }
    }
    return published ?: objects.firstNotNullOfOrNull { transport -> transport.stringOf("url")?.let(::serverOfUrl) }
}

private fun JsonObject.stringOf(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

private fun serverOfUrl(url: String): MatrixRtcCallServer? {
    val uri = runCatchingExceptions { URI(url) }.getOrNull() ?: return null
    val host = uri.host?.takeIf { it.isNotEmpty() } ?: return null
    val port = when {
        uri.port > 0 -> uri.port
        uri.scheme.equals("http", ignoreCase = true) || uri.scheme.equals("ws", ignoreCase = true) -> HTTP_PORT
        else -> HTTPS_PORT
    }
    return MatrixRtcCallServer(host = host.lowercase(), port = port)
}
