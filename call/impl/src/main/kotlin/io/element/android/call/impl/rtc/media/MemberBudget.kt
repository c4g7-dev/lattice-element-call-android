/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.rtc.media

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/** Lattice: one of our video tracks as the server's budget counts it, as the desktop's `BudgetedTrack`. */
internal data class BudgetedTrack(
    /** What it would be sent at without the budget: what the user chose, or the default, in bit/s. */
    val chosen: Long,
    /** The pixels of a frame as it is sent, for its floor. */
    val pixels: Long,
)

/** Lattice: the bitrates our tracks' full layers are held to, in bit/s; a track not given has none. */
internal data class MemberBudget(
    val share: Long? = null,
    /** Those of the further shares, in their order. */
    val otherShares: List<Long> = emptyList(),
    val camera: Long? = null,
)

/**
 * Lattice: the server's budget divided between our tracks, the desktop's `serverMemberBudget` (element-call
 * `src/state/egressBudget.ts`) to the number, so that a member sends the same from either.
 *
 * The media server sends a copy of each of our tracks to every viewer, so all of them together get the budget divided
 * by the number of viewers (one at the least). The shares' sound is taken off that first, as it is; the share, the
 * further shares and the camera divide the rest in proportion to what each would be sent at. None goes below the floor
 * that keeps its picture usable ([ServerBudget.floor]), the others getting what is left then, and none above what was
 * chosen: the budget only ever lowers.
 */
internal fun serverMemberBudget(
    viewers: Int,
    budgetMbps: Double,
    share: BudgetedTrack? = null,
    otherShares: List<BudgetedTrack> = emptyList(),
    camera: BudgetedTrack? = null,
    audio: Long = 0,
): MemberBudget {
    val perViewer = budgetMbps * BITS_PER_MEGABIT / max(1, viewers) - max(0L, audio)
    val split = splitBudget(perViewer, listOf(share, camera) + otherShares)
    return MemberBudget(
        share = split[0],
        otherShares = split.drop(2).map { it ?: 0L },
        camera = split[1],
    )
}

private const val BITS_PER_MEGABIT = 1_000_000.0

private data class OpenTrack(val index: Int, val chosen: Double, val least: Double)

/**
 * Divides [allowance] between [tracks] in proportion to what each would be sent at. A track whose part would fall below
 * its floor gets the floor (or what it chose, if that is less), and the others divide what is left.
 */
private fun splitBudget(allowance: Double, tracks: List<BudgetedTrack?>): List<Long?> {
    val result = MutableList<Long?>(tracks.size) { null }
    var left = max(0.0, allowance)
    var open = tracks.mapIndexedNotNull { index, track ->
        track?.let { OpenTrack(index, it.chosen.toDouble(), min(it.chosen, ServerBudget.floor(it.pixels)).toDouble()) }
    }
    while (open.isNotEmpty()) {
        val total = open.sumOf { it.chosen }
        val available = left
        val fits = total <= available
        val part = { chosen: Double -> if (fits) chosen else available * chosen / total }
        // All of what was chosen fits, and nothing is pinned; otherwise a part below its floor is pinned there.
        val pinned = if (fits) emptyList() else open.filter { part(it.chosen) < it.least }
        if (pinned.isEmpty()) {
            open.forEach { result[it.index] = part(it.chosen).roundToLong() }
            open = emptyList()
        } else {
            pinned.forEach {
                result[it.index] = it.least.roundToLong()
                left = max(0.0, left - it.least)
            }
            open = open - pinned.toSet()
        }
    }
    return result
}
