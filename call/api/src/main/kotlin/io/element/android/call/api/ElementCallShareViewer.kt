/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.api

import io.element.android.call.api.rtc.id.UserId

/**
 * Lattice: one person who sees a screen share, counted once however many of their devices are in the call.
 *
 * @property userId who.
 * @property isOlderApp they are on an app that does not say what it watches, so receives every share, this one included:
 * it is not known that they look at it, only that they can.
 */
data class ElementCallShareViewer(
    val userId: UserId,
    val isOlderApp: Boolean,
)
