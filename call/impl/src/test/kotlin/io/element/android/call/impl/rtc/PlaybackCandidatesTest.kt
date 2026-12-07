/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.impl.rtc

import com.google.common.truth.Truth.assertThat
import io.element.android.call.api.rtc.MatrixRtcStreamKind
import io.element.android.call.api.rtc.MatrixRtcStreamRef
import io.element.android.call.api.rtc.MatrixRtcTileKind
import io.element.android.call.test.aRoster
import io.element.android.call.test.aTile
import org.junit.Test

class PlaybackCandidatesTest {
    /** A sharer is two tiles and two things to hear: their voice, and what their screen plays. */
    @Test
    fun `every remote person tile is a candidate for its voice and every watched remote share for its audio, once`() {
        val order = aRoster(aTile("A", MatrixRtcTileKind.SCREEN_SHARE), aTile("A"), aTile("B")).order

        assertThat(playbackCandidates(order, localMemberId = "me", watchedShares = setOf("A"))).containsExactly(
            MatrixRtcStreamRef("A", MatrixRtcStreamKind.SCREEN_SHARE_AUDIO),
            MatrixRtcStreamRef("A", MatrixRtcStreamKind.MICROPHONE),
            MatrixRtcStreamRef("B", MatrixRtcStreamKind.MICROPHONE),
        )
    }

    /** Our own tile is never in the order, but the id guard holds even if it were; our own share's audio is what the phone already plays. */
    @Test
    fun `we are never a candidate, and neither is our own share`() {
        val order = aRoster(aTile("me"), aTile("me", MatrixRtcTileKind.SCREEN_SHARE)).order

        assertThat(playbackCandidates(order, localMemberId = "me", watchedShares = setOf("me"))).isEmpty()
    }

    /** Lattice: a share nobody here watches is not received, and so not heard; its sharer's voice still is. */
    @Test
    fun `a share that is not watched is not a candidate for its audio`() {
        val order = aRoster(aTile("A", MatrixRtcTileKind.SCREEN_SHARE), aTile("A"), aTile("B", MatrixRtcTileKind.SCREEN_SHARE), aTile("B")).order

        assertThat(playbackCandidates(order, localMemberId = "me", watchedShares = setOf("B"))).containsExactly(
            MatrixRtcStreamRef("A", MatrixRtcStreamKind.MICROPHONE),
            MatrixRtcStreamRef("B", MatrixRtcStreamKind.SCREEN_SHARE_AUDIO),
            MatrixRtcStreamRef("B", MatrixRtcStreamKind.MICROPHONE),
        )
    }

    /** Lattice: a member's second and third shares are each heard on their own, while watched on their own. */
    @Test
    fun `each share of one member is a candidate for its own audio, while it is watched`() {
        val order = aRoster(
            aTile("A", MatrixRtcTileKind.SCREEN_SHARE),
            aTile("A", MatrixRtcTileKind.SCREEN_SHARE_2),
            aTile("A", MatrixRtcTileKind.SCREEN_SHARE_3),
            aTile("A"),
        ).order

        assertThat(playbackCandidates(order, localMemberId = "me", watchedShares = setOf("A#2", "A#3"))).containsExactly(
            MatrixRtcStreamRef("A", MatrixRtcStreamKind.SCREEN_SHARE_AUDIO_2),
            MatrixRtcStreamRef("A", MatrixRtcStreamKind.SCREEN_SHARE_AUDIO_3),
            MatrixRtcStreamRef("A", MatrixRtcStreamKind.MICROPHONE),
        )
        assertThat(playbackCandidates(order, localMemberId = "me", watchedShares = setOf("A"))).containsExactly(
            MatrixRtcStreamRef("A", MatrixRtcStreamKind.SCREEN_SHARE_AUDIO),
            MatrixRtcStreamRef("A", MatrixRtcStreamKind.MICROPHONE),
        )
    }
}
