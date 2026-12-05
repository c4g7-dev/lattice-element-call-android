/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.api

/**
 * Lattice: the budget the user's homeserver publishes for calls, as the desktop reads it: how much its media server may
 * send, to everybody, in Mbit/s (`io.lattice.media.server_egress_budget_mbps` in its `.well-known/matrix/client`).
 *
 * The host reads it, the call asks for it once per call, when the call is asked for. With a budget the call holds its
 * screen share and the top layer of its camera, each, to the budget divided by the people who watch them (everybody in
 * the call but us), never below a floor that keeps the picture usable and never above what they would be sent at
 * without it. A figure that is not a number from 0.001 to 100 000 is no budget.
 */
fun interface ElementCallServerBudget {
    /** The server's budget in Mbit/s, or null when it publishes none or it could not be read. */
    suspend fun egressBudgetMbps(): Double?
}
