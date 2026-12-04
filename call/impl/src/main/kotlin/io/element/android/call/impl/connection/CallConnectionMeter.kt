/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.connection

import io.element.android.call.api.ElementCallConnectionQuality
import io.element.android.call.api.ElementCallConnectionStats
import io.element.android.call.api.ElementCallVideoSend
import io.element.android.call.api.rtc.MatrixRtcReceiveStats
import io.element.android.call.api.rtc.MatrixRtcSendStats
import io.element.android.call.api.rtc.MatrixRtcStreamKind
import io.element.android.call.api.rtc.MatrixRtcStreamRef
import io.element.android.call.api.rtc.MatrixRtcVideoCodec
import kotlinx.collections.immutable.toImmutableList
import kotlin.math.roundToInt

/** Below these, in ms and in percent, a connection is good; below the fair ones, fair; poor beyond. As on the desktop. */
internal const val GOOD_PING_MS = 120
internal const val GOOD_LOSS_PERCENT = 2f
internal const val FAIR_PING_MS = 250
internal const val FAIR_LOSS_PERCENT = 6f

/** Over how long the quality is taken, so that one bad reading does not flip the bars. */
internal const val QUALITY_WINDOW_MS = 6_000L

/** How far back the pings are kept, and drawn. */
internal const val PING_HISTORY_SECONDS = 60

/**
 * The quality of a connection from its ping and its packet loss, both under the limits of a level. What is not known
 * counts as fine: a call with nobody else in it has no loss to measure.
 */
internal fun connectionQuality(pingMs: Float?, lossPercent: Float?): ElementCallConnectionQuality {
    val ping = pingMs ?: 0f
    val loss = lossPercent ?: 0f
    return when {
        ping < GOOD_PING_MS && loss < GOOD_LOSS_PERCENT -> ElementCallConnectionQuality.GOOD
        ping < FAIR_PING_MS && loss < FAIR_LOSS_PERCENT -> ElementCallConnectionQuality.FAIR
        else -> ElementCallConnectionQuality.POOR
    }
}

/**
 * Lattice: how the call's connection is, from what is measured of it, as the desktop tells it: the pings to the call's
 * server, the packets of what we receive, and what our camera and screen send.
 *
 * Fed from more than one coroutine, hence synchronized; every time is on one monotonic clock, in ms.
 */
internal class CallConnectionMeter {
    private data class Ping(val atMs: Long, val ms: Int?)

    private data class Packets(val atMs: Long, val received: Long, val lost: Long)

    private data class Sent(val atMs: Long, val bytes: Long)

    /** The call server's host name, once it is known. */
    @Volatile
    var server: String? = null

    private val pings = ArrayDeque<Ping>()
    private val packets = ArrayDeque<Packets>()
    private var lastReceive: Map<MatrixRtcStreamRef, MatrixRtcReceiveStats> = emptyMap()
    private var jitterMs: Int? = null
    private val lastSent = mutableMapOf<MatrixRtcStreamKind, Sent>()
    private val sending = mutableMapOf<MatrixRtcStreamKind, ElementCallVideoSend>()

    /** A ping's answer, or null when the server did not answer: a gap in the graph until the next one. */
    @Synchronized
    fun onPing(nowMs: Long, pingMs: Int?) {
        // A clock that went back: what came after is not history.
        while (pings.isNotEmpty() && pings.last().atMs > nowMs) pings.removeLast()
        pings.addLast(Ping(nowMs, pingMs))
        // Kept: the minute, and the one ping before it, which says what held when it began.
        val start = nowMs - PING_HISTORY_SECONDS * 1000L
        while (pings.size > 1 && pings[1].atMs <= start) pings.removeFirst()
    }

    /**
     * The receive counters of the streams we play, as the core polls them about once a second. Cumulative, so what counts is
     * how much each stream moved since the last reading; a stream that came or went in between has no move to tell.
     */
    @Synchronized
    fun onReceiveStats(nowMs: Long, stats: Map<MatrixRtcStreamRef, MatrixRtcReceiveStats>) {
        var received = 0L
        var lost = 0L
        val jitters = mutableListOf<Double>()
        for ((stream, now) in stats) {
            val before = lastReceive[stream] ?: continue
            val movedReceived = (now.packetsReceived - before.packetsReceived).coerceAtLeast(0)
            // Reported as a signed delta against what was expected, so it can go back: that is no loss.
            val movedLost = (now.packetsLost - before.packetsLost).coerceAtLeast(0)
            received += movedReceived
            lost += movedLost
            // Only a voice that is heard: a muted microphone's last report says nothing about now.
            if (stream.kind == MatrixRtcStreamKind.MICROPHONE && movedReceived > 0) jitters.add(now.jitter)
        }
        lastReceive = stats
        packets.addLast(Packets(nowMs, received, lost))
        while (packets.isNotEmpty() && nowMs - packets.first().atMs >= QUALITY_WINDOW_MS) packets.removeFirst()
        jitterMs = jitters.maxOrNull()?.let { (it * 1000).roundToInt() }
    }

    /** What our own video of [kind] sends now, or null when it sends nothing. */
    @Synchronized
    fun onSendStats(nowMs: Long, kind: MatrixRtcStreamKind, stats: MatrixRtcSendStats?) {
        val active = stats?.layers?.filter { it.isActive && it.frameWidth > 0 && it.frameHeight > 0 }.orEmpty()
        if (stats == null || active.isEmpty()) {
            lastSent.remove(kind)
            sending.remove(kind)
            return
        }
        val bytes = stats.layers.sumOf { it.bytesSent }
        val before = lastSent[kind]
        // A second apart or near it, and counters that did not start over (a track published anew).
        val seconds = before?.takeIf { bytes >= it.bytes }?.let { (nowMs - it.atMs) / 1000.0 }?.takeIf { it > 0.5 }
        val bitsPerSecond = if (before != null && seconds != null) {
            ((bytes - before.bytes) * 8 / seconds).toLong()
        } else {
            sending[kind]?.bitsPerSecond
        }
        lastSent[kind] = Sent(nowMs, bytes)
        val largest = active.maxBy { it.frameWidth * it.frameHeight }
        sending[kind] = ElementCallVideoSend(
            width = largest.frameWidth,
            height = largest.frameHeight,
            framesPerSecond = largest.framesPerSecond.roundToInt(),
            bitsPerSecond = bitsPerSecond,
            limitation = largest.qualityLimitation,
        )
    }

    /** Forget what our camera and screen sent: the card is closed, and the next time they are read anew. */
    @Synchronized
    fun forgetSending() {
        lastSent.clear()
        sending.clear()
    }

    /**
     * The connection as the bars and the card show it, or null while nothing at all was measured: no ping answered or
     * failed, no packet counted, nothing of ours sent.
     */
    @Synchronized
    fun reading(
        nowMs: Long,
        isEndToEndEncrypted: Boolean?,
        videoCodec: MatrixRtcVideoCodec?,
    ): ElementCallConnectionStats? {
        val lossPercent = lossPercent()
        val history = history(nowMs)
        val lastPing = pings.lastOrNull()
        if (lastPing == null && lossPercent == null && sending.isEmpty()) return null
        // The pings of the window, or the last one when none came in it: with the card closed one comes every few seconds.
        val recentPings = pings.filter { nowMs - it.atMs < QUALITY_WINDOW_MS }.mapNotNull { it.ms }
        val smoothedPing = recentPings.takeIf { it.isNotEmpty() }?.average()?.toFloat() ?: lastPing?.ms?.toFloat()
        val known = history.filterNotNull()
        return ElementCallConnectionStats(
            quality = connectionQuality(smoothedPing, lossPercent),
            pingMs = lastPing?.ms,
            averagePingMs = known.takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
            pingHistory = history.toImmutableList(),
            lossInPercent = lossPercent,
            jitterMs = jitterMs,
            server = server,
            isEndToEndEncrypted = isEndToEndEncrypted,
            videoCodec = videoCodec,
            camera = sending[MatrixRtcStreamKind.CAMERA],
            screenShare = sending[MatrixRtcStreamKind.SCREEN_SHARE],
        )
    }

    /** Of the packets meant for us over the window, the share lost, in percent; null when none was meant for us. */
    private fun lossPercent(): Float? {
        val received = packets.sumOf { it.received }
        val lost = packets.sumOf { it.lost }
        val expected = received + lost
        return if (expected <= 0) null else lost * 100f / expected
    }

    /** One value a second for the last minute, oldest first, the last of them now: the ping that held then, or null. */
    private fun history(nowMs: Long): List<Int?> {
        val out = ArrayList<Int?>(PING_HISTORY_SECONDS)
        var next = 0
        var held: Int? = null
        for (second in PING_HISTORY_SECONDS - 1 downTo 0) {
            val at = nowMs - second * 1000L
            while (next < pings.size && pings[next].atMs <= at) held = pings[next++].ms
            out.add(held)
        }
        return out
    }
}
