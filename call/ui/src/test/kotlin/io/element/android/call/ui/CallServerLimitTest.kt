/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.Locale

class CallServerLimitTest {
    @Test
    fun `a server's limit is said in Mbit per second, with a decimal from 1 on and two below`() {
        assertThat(serverLimitMbps(2_500_000, Locale.UK)).isEqualTo("2.5")
        assertThat(serverLimitMbps(10_000_000, Locale.UK)).isEqualTo("10")
        assertThat(serverLimitMbps(6_666_667, Locale.UK)).isEqualTo("6.7")
        assertThat(serverLimitMbps(1_500_000, Locale.UK)).isEqualTo("1.5")
        assertThat(serverLimitMbps(666_667, Locale.UK)).isEqualTo("0.67")
        assertThat(serverLimitMbps(2_666_667, Locale.UK)).isEqualTo("2.7")
        // In the reader's own way of writing numbers.
        assertThat(serverLimitMbps(2_500_000, Locale.GERMANY)).isEqualTo("2,5")
    }
}
