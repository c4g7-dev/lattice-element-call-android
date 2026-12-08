/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.rtc.media

import io.element.android.call.api.rtc.MatrixRtcCameraResolution
import io.element.android.call.api.rtc.MatrixRtcServerBudget
import io.element.android.call.api.rtc.MatrixRtcStreamKind
import io.element.android.call.api.rtc.MatrixRtcVideoCodec
import org.matrix.rtc.FfiVideoEncodingLimits
import timber.log.Timber

/**
 * Lattice: the server's budget as our video publications are sent under it: the budget and the viewers the controller
 * last said, the camera and the screen share as they are published, and what each publication's encoding was last set
 * to. The camera, the share and the share's sound divide what one viewer gets of us as the desktop's
 * [serverMemberBudget] divides it; whenever any of that changes, [wanted] says which publications are to be encoded
 * otherwise, and the session changes them while they run.
 *
 * The camera is sent to everybody in the call, so it is held with [MatrixRtcServerBudget.viewers]; the share only to
 * the people who see it, so it is held with [MatrixRtcServerBudget.viewersOfShare]. Each is the desktop's number for its
 * viewers.
 */
internal class PublicationBudgets {
    /** The camera as it is published: the size of its top layer, and what that is sent at without the budget. */
    private data class Camera(val width: Int, val height: Int, val chosen: Long, val isSending: Boolean = true) {
        val track get() = BudgetedTrack(chosen, width.toLong() * height)
    }

    /** The screen share as it runs: its size, what it is sent at without the budget, and its frame rate. */
    private data class Share(val width: Int, val height: Int, val chosen: Long, val framesPerSecond: Int) {
        val track get() = BudgetedTrack(chosen, width.toLong() * height)
    }

    /** What a publication's encoding was last set to. */
    private data class Applied(val bitrate: Long, val framesPerSecond: Int?)

    /** The server's budget and our viewers now; null without a budget. */
    @get:Synchronized
    @set:Synchronized
    var budget: MatrixRtcServerBudget? = null

    private var camera: Camera? = null
    private var share: Share? = null

    /** What the share's sound is sent at, 0 without one. */
    private var shareAudioBps = 0L
    private val applied = HashMap<MatrixRtcStreamKind, Applied>()

    /**
     * The encoding of the camera's publication, [width] by [height]: its top layer held to the budget where that lowers
     * what LiveKit would send it at, its frame rate LiveKit's own. Null where nothing lowers it, which leaves the encoding
     * to the core, as upstream. The camera counts as sending from here on, see [setCameraSending].
     *
     * Lattice: at [resolution]'s own bitrate where it has one and the camera reaches its size (1080p at 6 Mbit/s), held to
     * the budget the same way.
     */
    @Synchronized
    fun cameraEncoding(
        width: Int,
        height: Int,
        codec: MatrixRtcVideoCodec,
        resolution: MatrixRtcCameraResolution = MatrixRtcCameraResolution.DEFAULT,
    ): FfiVideoEncodingLimits? {
        val own = resolution.maxBitrateBps?.takeIf { minOf(width, height) >= resolution.shortEdge }
        val chosen = own ?: CameraDefaultBitrate.of(width, height, codec)
        camera = Camera(width, height, chosen)
        val bitrate = bitrates().camera ?: chosen
        applied[MatrixRtcStreamKind.CAMERA] = Applied(bitrate, framesPerSecond = null)
        log(MatrixRtcStreamKind.CAMERA)
        return FfiVideoEncodingLimits(maxBitrateBps = bitrate.toULong(), maxFramerate = null).takeIf { bitrate < chosen || own != null }
    }

    /** Whether the camera sends: one turned off stays published, muted, and takes nothing from the budget. */
    @Synchronized
    fun setCameraSending(isSending: Boolean) {
        camera = camera?.copy(isSending = isSending)
    }

    /**
     * The encoding of a screen share of [width] by [height] at [chosen] bit/s and [framesPerSecond]: held to the budget
     * where that lowers it. The share counts as running from here on, until [forget].
     */
    @Synchronized
    fun screenEncoding(width: Int, height: Int, chosen: Long, framesPerSecond: Int): FfiVideoEncodingLimits {
        share = Share(width, height, chosen, framesPerSecond)
        val bitrate = bitrates().share ?: chosen
        applied[MatrixRtcStreamKind.SCREEN_SHARE] = Applied(bitrate, framesPerSecond)
        log(MatrixRtcStreamKind.SCREEN_SHARE)
        return FfiVideoEncodingLimits(maxBitrateBps = bitrate.toULong(), maxFramerate = framesPerSecond.toUInt())
    }

    /** The running share, changed while it runs to [width] by [height] at [chosen] bit/s and [framesPerSecond]. */
    @Synchronized
    fun changeShare(width: Int, height: Int, chosen: Long, framesPerSecond: Int) {
        if (share != null) share = Share(width, height, chosen, framesPerSecond)
    }

    /** What the share's sound is sent at, 0 when it has none. */
    @Synchronized
    fun setShareAudio(bitsPerSecond: Long) {
        shareAudioBps = bitsPerSecond.coerceAtLeast(0)
    }

    /**
     * The publications among [published] whose encoding is to change, to what: those the budget or their own choices now
     * hold otherwise than they were last set to. Each is the bitrate of its top layer, with a share's frame rate. Told
     * back through [applied] once set. A camera that does not send is left as it is.
     */
    @Synchronized
    fun wanted(published: Set<MatrixRtcStreamKind>): Map<MatrixRtcStreamKind, FfiVideoEncodingLimits> {
        val bitrates = bitrates()
        val wanted = buildMap {
            camera?.takeIf { it.isSending && MatrixRtcStreamKind.CAMERA in published }?.let {
                put(MatrixRtcStreamKind.CAMERA, Applied(bitrates.camera ?: it.chosen, framesPerSecond = null))
            }
            share?.takeIf { MatrixRtcStreamKind.SCREEN_SHARE in published }?.let {
                put(MatrixRtcStreamKind.SCREEN_SHARE, Applied(bitrates.share ?: it.chosen, it.framesPerSecond))
            }
        }
        return wanted
            .filter { (kind, encoding) -> applied[kind] != encoding }
            .mapValues { (_, encoding) ->
                FfiVideoEncodingLimits(maxBitrateBps = encoding.bitrate.toULong(), maxFramerate = encoding.framesPerSecond?.toUInt())
            }
    }

    /** The publication of [kind] was set to [encoding]. */
    @Synchronized
    fun applied(kind: MatrixRtcStreamKind, encoding: FfiVideoEncodingLimits) {
        val bitrate = encoding.maxBitrateBps?.toLong() ?: return
        applied[kind] = Applied(bitrate, encoding.maxFramerate?.toInt())
        log(kind)
    }

    /** What the budget holds the publication of [kind] to now, in bit/s; null where it does not lower it, or there is none. */
    @Synchronized
    fun limitOf(kind: MatrixRtcStreamKind): Long? {
        val chosen = when (kind) {
            MatrixRtcStreamKind.CAMERA -> camera?.chosen
            MatrixRtcStreamKind.SCREEN_SHARE -> share?.chosen
            else -> null
        } ?: return null
        return applied[kind]?.bitrate?.takeIf { it < chosen }
    }

    /**
     * Lattice: what the budget would hold a share of [width] by [height] at [chosen] bit/s, with sound at [audioBps], to,
     * beside the camera as it sends; null where it would not lower it. Nothing is kept. Before a share everybody in the
     * call counts as a viewer, as who will watch it is not known yet; while one runs, the people who see it, for the
     * share as it would be changed to.
     */
    @Synchronized
    fun screenLimit(width: Int, height: Int, chosen: Long, audioBps: Long = 0): Long? {
        val budget = budget ?: return null
        val mbps = ServerBudget.validMbps(budget.mbps) ?: return null
        val limit = serverMemberBudget(
            viewers = if (share != null) budget.viewersOfShare else budget.viewers,
            budgetMbps = mbps,
            share = BudgetedTrack(chosen, width.toLong() * height),
            camera = camera?.takeIf { it.isSending }?.track,
            audio = audioBps,
        ).share ?: return null
        return limit.takeIf { it < chosen }
    }

    /** The publication of [kind] is gone; the share's sound goes with the share. */
    @Synchronized
    fun forget(kind: MatrixRtcStreamKind) {
        when (kind) {
            MatrixRtcStreamKind.CAMERA -> camera = null
            MatrixRtcStreamKind.SCREEN_SHARE -> {
                share = null
                shareAudioBps = 0
            }
            else -> Unit
        }
        applied.remove(kind)
    }

    @Synchronized
    fun clear() {
        camera = null
        share = null
        shareAudioBps = 0
        applied.clear()
    }

    /** What the budget holds the camera and the share to now, each with its own viewers; their own choice without a budget. */
    private fun bitrates(): MemberBudget {
        val budget = budget
        val mbps = ServerBudget.validMbps(budget?.mbps)
        val camera = camera?.takeIf { it.isSending }?.track
        val share = share?.track
        if (budget == null || mbps == null) return MemberBudget(share = share?.chosen, camera = camera?.chosen)
        val audio = if (share != null) shareAudioBps else 0L
        return MemberBudget(
            share = share?.let {
                serverMemberBudget(viewers = budget.viewersOfShare, budgetMbps = mbps, share = it, camera = camera, audio = audio).share
            },
            camera = camera?.let {
                serverMemberBudget(viewers = budget.viewers, budgetMbps = mbps, share = share, camera = it, audio = audio).camera
            },
        )
    }

    private fun log(kind: MatrixRtcStreamKind) {
        val budget = budget ?: return
        val limit = limitOf(kind) ?: return
        val viewers = if (kind == MatrixRtcStreamKind.SCREEN_SHARE) budget.viewersOfShare else budget.viewers
        Timber.i("MatrixRTC: the server's ${budget.mbps} Mbit/s for $viewers viewer(s) holds the $kind to ${limit / 1000} kbit/s")
    }
}
