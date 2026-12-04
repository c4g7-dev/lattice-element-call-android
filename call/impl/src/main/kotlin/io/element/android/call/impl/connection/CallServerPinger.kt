/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.connection

import io.element.android.call.api.rtc.MatrixRtcCallServer
import io.element.android.call.impl.util.runCatchingExceptions
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.time.TimeSource

/** Lattice: how long the call's server takes to answer, in ms, or null when it did not. */
internal fun interface CallServerPinger {
    suspend fun ping(server: MatrixRtcCallServer): Int?

    companion object {
        /** Never answers: for a stack that has no network of its own, such as a test's. */
        val NONE = CallServerPinger { null }
    }
}

/**
 * Pings by opening a TCP connection to the server and closing it again: the time the handshake takes is one round trip,
 * which is what the desktop's ping is. No ICMP, which an app cannot send, and nothing but the handshake is sent.
 *
 * The name is looked up first and not timed: the system keeps it, and its first lookup is no part of the round trip.
 */
internal class TcpCallServerPinger(
    private val dispatcher: CoroutineDispatcher,
    private val timeoutMs: Int = PING_TIMEOUT_MS,
) : CallServerPinger {
    override suspend fun ping(server: MatrixRtcCallServer): Int? = withContext(dispatcher) {
        runCatchingExceptions {
            val address = InetAddress.getByName(server.host)
            Socket().use { socket ->
                val start = TimeSource.Monotonic.markNow()
                socket.connect(InetSocketAddress(address, server.port), timeoutMs)
                start.elapsedNow().inWholeMilliseconds.toInt()
            }
        }.getOrNull()
    }

    private companion object {
        const val PING_TIMEOUT_MS = 2_000
    }
}
