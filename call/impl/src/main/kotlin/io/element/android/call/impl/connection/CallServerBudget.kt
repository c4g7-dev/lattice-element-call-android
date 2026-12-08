/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.connection

import io.element.android.call.api.ElementCallServerBudget
import io.element.android.call.api.rtc.MatrixRtcMediaSession
import io.element.android.call.api.rtc.MatrixRtcServerBudget
import io.element.android.call.impl.rtc.media.ServerBudget
import io.element.android.call.impl.util.runCatchingExceptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Lattice: the homeserver's budget for one call, read when the call is asked for, while it is joined, and handed to the
 * call's media session with the viewers there are, as people come, go, and start or stop watching our screen.
 */
internal class CallServerBudget(private val reading: Deferred<Double?>) {
    /** The budget, waited for at most [wait]; null without one, or when it is not read by then. */
    suspend fun await(wait: Duration): Double? = withTimeoutOrNull(wait) { reading.await() }

    /**
     * The budget, the viewers of [memberCount] (ourselves included) and the people who see our screen share, [shareViewers]
     * (null while we do not share), to [session], for as long as the caller lives.
     */
    suspend fun follow(
        memberCount: Flow<Int>,
        session: MatrixRtcMediaSession,
        shareViewers: Flow<Int?> = flowOf(null),
        onApplied: () -> Unit = {},
    ) {
        val mbps = reading.await() ?: return
        combine(memberCount.map { viewersOf(it) }, shareViewers) { viewers, ofShare ->
            MatrixRtcServerBudget(mbps = mbps, viewers = viewers, shareViewers = ofShare?.coerceAtLeast(0))
        }
            .distinctUntilChanged()
            .collect { budget ->
                session.setServerBudget(budget)
                onApplied()
            }
    }

    fun cancel() = reading.cancel()

    companion object {
        /** How long the host has to read the budget: past this the call goes on without one. */
        val READ_TIMEOUT = 10.seconds

        /** Start reading the budget from [source], in [scope]. */
        fun read(scope: CoroutineScope, source: ElementCallServerBudget): CallServerBudget = CallServerBudget(scope.async { readValid(source) })

        /** The budget [source] gives, where it is one (see [ServerBudget.validMbps]); a failure is none. */
        suspend fun readValid(source: ElementCallServerBudget): Double? {
            val mbps = withTimeoutOrNull(READ_TIMEOUT) {
                runCatchingExceptions { source.egressBudgetMbps() }
                    .onFailure { Timber.w(it, "ElementCall: could not read the server's budget for calls") }
                    .getOrNull()
            }
            return ServerBudget.validMbps(mbps).also { valid ->
                when {
                    valid != null -> Timber.i("ElementCall: the server's budget for calls is $valid Mbit/s")
                    mbps != null -> Timber.w("ElementCall: the server's budget for calls, $mbps Mbit/s, is not one, ignored")
                }
            }
        }

        /** Everybody in the call but us: the media server sends each of them a copy of what we send. */
        fun viewersOf(memberCount: Int): Int = (memberCount - 1).coerceAtLeast(0)
    }
}
