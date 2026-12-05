/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.api

import io.element.android.call.api.rtc.MatrixRtcQualityLimitation
import io.element.android.call.api.rtc.MatrixRtcVideoCodec
import kotlinx.collections.immutable.ImmutableList

/** Lattice: how good the call's connection is, as the desktop's signal bars say it: three, two or one. */
enum class ElementCallConnectionQuality {
    GOOD,
    FAIR,
    POOR,
}

/**
 * Lattice: how the call's connection is, for its signal bars and the card behind them, as on the desktop.
 *
 * What the stack can measure, and no more. The ping is how long it takes to open a connection to the call's server and
 * back; the losses and the jitter are of what we receive, which is all the core reports; what we send is told only for
 * our camera and our screen, and only while the card is open.
 */
data class ElementCallConnectionStats(
    val quality: ElementCallConnectionQuality,
    /** The last ping, in ms, or null before the first answer or when the server did not answer. */
    val pingMs: Int?,
    /** The mean of [pingHistory]'s pings, or null without any. */
    val averagePingMs: Int?,
    /** One value a second for the last minute, oldest first, the last of them now: the ping that held then, or null. */
    val pingHistory: ImmutableList<Int?>,
    /** Of the packets sent to us over the last seconds, the share that was lost, in percent; null before any arrived. */
    val lossInPercent: Float?,
    /** How unevenly the voices we hear arrive, in ms; null without one. */
    val jitterMs: Int?,
    /** The call server's host name, or null where it is not known. */
    val server: String?,
    /**
     * Whether the media is seen to be encrypted end to end: true once somebody's frames were decrypted, false while every
     * frame seen failed to be, null before any was seen (alone in the call).
     */
    val isEndToEndEncrypted: Boolean?,
    /** The codec our camera and our screen are sent with, Auto as what it stands for; null before media. */
    val videoCodec: MatrixRtcVideoCodec? = null,
    /** Our camera as it is sent, while the card is open and the camera is on. */
    val camera: ElementCallVideoSend? = null,
    /** Our screen as it is sent, while the card is open and we share it. */
    val screenShare: ElementCallVideoSend? = null,
    /**
     * Lattice: what the server's budget holds our camera's top layer to, in bit/s, while the camera is on; null where it
     * does not lower it.
     */
    val cameraServerLimitBps: Long? = null,
    /** Lattice: what the server's budget holds our screen share to, in bit/s, while we share; null where it does not lower it. */
    val screenShareServerLimitBps: Long? = null,
)

/** Lattice: a picture of ours as it goes out: its largest layer that is sent, and the bits of all of them. */
data class ElementCallVideoSend(
    val width: Int,
    val height: Int,
    val framesPerSecond: Int,
    /** Null until two readings were a second apart. */
    val bitsPerSecond: Long?,
    val limitation: MatrixRtcQualityLimitation,
)
