/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.ui

import com.google.common.truth.Truth.assertThat
import io.element.android.call.api.ElementCallConnection
import io.element.android.call.api.ElementCallConnectionQuality
import io.element.android.call.api.ElementCallInterruption
import io.element.android.call.api.rtc.MatrixRtcConnectionState
import org.junit.Test

class CallSignalLevelTest {
    @Test
    fun `no bars before the call is connected`() {
        assertThat(signalLevelOf(ElementCallConnection.Joining, emptyList(), null, aConnectionStats())).isNull()
        assertThat(signalLevelOf(ElementCallConnection.ConnectingMedia, emptyList(), null, null)).isNull()
    }

    @Test
    fun `connected and not measured yet is all bars, as on the desktop`() {
        assertThat(signalLevelOf(ElementCallConnection.Connected, emptyList(), MatrixRtcConnectionState.CONNECTED, null)).isEqualTo(CallSignalLevel.GOOD)
    }

    @Test
    fun `the bars follow the quality`() {
        fun level(quality: ElementCallConnectionQuality) =
            signalLevelOf(ElementCallConnection.Connected, emptyList(), MatrixRtcConnectionState.CONNECTED, aConnectionStats(quality = quality))
        assertThat(level(ElementCallConnectionQuality.GOOD)).isEqualTo(CallSignalLevel.GOOD)
        assertThat(level(ElementCallConnectionQuality.FAIR)).isEqualTo(CallSignalLevel.FAIR)
        assertThat(level(ElementCallConnectionQuality.POOR)).isEqualTo(CallSignalLevel.POOR)
    }

    @Test
    fun `our own media reconnecting is said over any quality`() {
        val good = aConnectionStats(quality = ElementCallConnectionQuality.GOOD)
        assertThat(signalLevelOf(ElementCallConnection.Connected, listOf(ElementCallInterruption.OwnMedia), null, good))
            .isEqualTo(CallSignalLevel.RECONNECTING)
        assertThat(signalLevelOf(ElementCallConnection.Connected, emptyList(), MatrixRtcConnectionState.RECONNECTING, good))
            .isEqualTo(CallSignalLevel.RECONNECTING)
        // Somebody else's media is theirs: our bars do not say it.
        assertThat(signalLevelOf(ElementCallConnection.Connected, listOf(ElementCallInterruption.OthersMedia), null, good))
            .isEqualTo(CallSignalLevel.GOOD)
    }
}
