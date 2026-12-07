/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.api.rtc

import io.element.android.call.api.rtc.id.RoomId
import io.element.android.call.api.rtc.id.UserId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Our participation in a call, as the core's `RtcCall`: one `(roomId, slotId)` pair, joined with
 * [MatrixRtcRoom.joinCall].
 *
 * Membership. Media is attached separately with [connectMedia], and what participants are actually
 * publishing belongs to the [MatrixRtcMediaSession] that returns - but [members] is available from the
 * moment we join, before there is any media at all.
 */
interface MatrixRtcCall : AutoCloseable {
    val roomId: RoomId
    val slotId: String

    /** Our own MSC4143 member id, minted by the core for this join. */
    val memberId: String

    /**
     * Voice or video, as the join settled it: the intent we started the call with, else the one the members
     * already in it agree on. Start the camera for [MatrixRtcCallIntent.VIDEO] only.
     */
    val intent: MatrixRtcCallIntent

    /**
     * Who the RTC core currently considers joined to this slot, ourselves included.
     *
     * The core's membership projection, not the media roster, so it is populated before - and
     * independently of - anything being published.
     */
    val members: StateFlow<List<MatrixRtcMembership>>

    /** How many memberships the core counts in this slot, ourselves included: the size of [members]. */
    val memberCount: StateFlow<Int>

    /** Where the call is, from the join on, with or without media. Ends on [MatrixRtcCallStatus.Ended]. */
    val status: StateFlow<MatrixRtcCallStatus>

    /**
     * Raise our hand on this membership. Our tile shows it at once; suspends until it has landed, however long signalling is
     * away, and succeeds early when a lower supersedes it or the call ends. Fails only on a refusal (feature-hq 034 C12).
     */
    suspend fun raiseHand(): Result<Unit>

    /** Lower our hand, as [raiseHand] raises it. A no-op while it is down. */
    suspend fun lowerHand(): Result<Unit>

    /**
     * Send a reaction on this membership. Fails inside the core's cooldown and when it has not landed within five seconds;
     * either way nothing is shown, ours included, since ours is drawn only when the core reports it (feature-hq 009 R12, R23).
     */
    suspend fun sendReaction(kind: MatrixRtcReactionKind): Result<Unit>

    /**
     * Connect to the media transport the call was joined on. Returns once the engine is up, without waiting for our own media
     * server, which the core connects as it would reconnect a lost one (feature-hq 034 C10).
     *
     * @param isSfuFallbackEnabled see [io.element.android.call.api.ElementCallOptions.isSfuFallbackEnabled].
     * @param videoCodec what the camera and every screen share of this session publish with (feature-hq 043 C2).
     * @param cameraResolution Lattice: the size the camera of this session is sent at.
     */
    suspend fun connectMedia(
        isSfuFallbackEnabled: Boolean = false,
        videoCodec: MatrixRtcVideoCodec = MatrixRtcVideoCodec.AUTO,
        cameraResolution: MatrixRtcCameraResolution = MatrixRtcCameraResolution.DEFAULT,
    ): Result<MatrixRtcMediaSession>

    /**
     * Leave the call, publishing a leave membership event. Returns without waiting for it to be sent: one attempt, and if it
     * fails the delayed leave or the membership's lifetime removes us (feature-hq 034 C10).
     */
    suspend fun leave(reason: MatrixRtcLeaveReason? = null): Result<Unit>

    /**
     * Lattice: this device as the other members address it, the user and the device of our membership; null where the call
     * cannot say, which leaves the call without what is said over to-device messages.
     */
    val ownDevice: MatrixRtcDevice?
        get() = null

    /**
     * Lattice: sends [contentJson] as a to-device message of [type], end-to-end encrypted, to [recipients]: devices of the
     * call's members, never anyone else. One attempt; a device it did not reach is logged and not retried. An implementation
     * that sends nothing succeeds.
     */
    suspend fun sendToDevice(type: String, contentJson: String, recipients: List<MatrixRtcDevice>): Result<Unit> = Result.success(Unit)

    /**
     * Lattice: the to-device messages of [type] this device receives while collected, encrypted or not: the caller decides
     * what it accepts. None from an implementation that receives nothing.
     */
    fun toDeviceMessages(type: String): Flow<MatrixRtcToDeviceMessage> = emptyFlow()
}

/** Lattice: one device of a call's member, as a to-device message is addressed. */
data class MatrixRtcDevice(
    val userId: UserId,
    val deviceId: String,
)

/**
 * Lattice: a to-device message as it arrived.
 *
 * @property sender the user who sent it: for an encrypted message the one its encryption vouches for.
 * @property contentJson its content, as JSON, decrypted.
 * @property isEncrypted whether it came end-to-end encrypted, which is all that makes [sender] more than a claim.
 */
data class MatrixRtcToDeviceMessage(
    val sender: String,
    val contentJson: String,
    val isEncrypted: Boolean,
)

/**
 * One MSC4143 membership of an RTC session, as the core sees it.
 *
 * [memberId] is minted by the core, fresh for every join, and is what every sticky event, media
 * roster entry and frame-encryption report is keyed by. A device that rejoined without leaving
 * therefore appears under a new id; matching on [userId] and [deviceId] is the only way to
 * recognise it as the same device.
 */
data class MatrixRtcMembership(
    val memberId: String,
    val userId: UserId,
    /** Null when the membership was not encrypted, so no device could be attested. */
    val deviceId: String?,
    /** The MSC4143 application type, for instance `m.call`. Null when the membership did not say. */
    val application: String?,
)

/**
 * Why we are leaving a call. [code] is the machine-readable MSC4143 reason.
 */
data class MatrixRtcLeaveReason(
    val code: String,
    val reason: String? = null,
)
