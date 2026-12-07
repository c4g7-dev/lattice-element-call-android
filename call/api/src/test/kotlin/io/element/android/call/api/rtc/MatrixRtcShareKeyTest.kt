/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.api.rtc

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Lattice: how each of a member's screen shares is named where shares are keyed by one string. */
class MatrixRtcShareKeyTest {
    @Test
    fun `a first share is its member id, as when a member had one share`() {
        assertThat(MatrixRtcTileId("abc", MatrixRtcTileKind.SCREEN_SHARE).shareKey).isEqualTo("abc")
        assertThat(screenShareTileOf("abc")).isEqualTo(MatrixRtcTileId("abc", MatrixRtcTileKind.SCREEN_SHARE))
    }

    @Test
    fun `a second and a third share are numbered, and read back`() {
        for (kind in listOf(MatrixRtcTileKind.SCREEN_SHARE, MatrixRtcTileKind.SCREEN_SHARE_2, MatrixRtcTileKind.SCREEN_SHARE_3)) {
            val id = MatrixRtcTileId("abc", kind)
            assertThat(screenShareTileOf(id.shareKey!!)).isEqualTo(id)
        }
        assertThat(MatrixRtcTileId("abc", MatrixRtcTileKind.SCREEN_SHARE_2).shareKey).isEqualTo("abc#2")
        assertThat(screenShareKey("abc", 3)).isEqualTo("abc#3")
    }

    @Test
    fun `a person has no share key`() {
        assertThat(MatrixRtcTileId("abc", MatrixRtcTileKind.PERSON).shareKey).isNull()
    }

    @Test
    fun `a key whose end is not a further share is a first share`() {
        assertThat(screenShareTileOf("abc#1")).isEqualTo(MatrixRtcTileId("abc#1", MatrixRtcTileKind.SCREEN_SHARE))
        assertThat(screenShareTileOf("abc#4")).isEqualTo(MatrixRtcTileId("abc#4", MatrixRtcTileKind.SCREEN_SHARE))
        assertThat(screenShareTileOf("abc#")).isEqualTo(MatrixRtcTileId("abc#", MatrixRtcTileKind.SCREEN_SHARE))
    }

    @Test
    fun `every share number names a picture, its sound and its tile`() {
        for (number in 1..MatrixRtcStreamKind.MAX_SCREEN_SHARES) {
            val picture = MatrixRtcStreamKind.screenShare(number)!!
            val sound = MatrixRtcStreamKind.screenShareAudio(number)!!
            val tile = MatrixRtcTileKind.screenShare(number)!!
            assertThat(picture.isScreenShare && !picture.isScreenShareAudio).isTrue()
            assertThat(sound.isScreenShareAudio && !sound.isScreenShare).isTrue()
            assertThat(listOf(picture.screenShareNumber, sound.screenShareNumber, tile.screenShareNumber)).containsExactly(number, number, number)
            assertThat(tile.videoStreamKind).isEqualTo(picture)
            assertThat(tile.audioStreamKind).isEqualTo(sound)
        }
        assertThat(MatrixRtcStreamKind.screenShare(0)).isNull()
        assertThat(MatrixRtcTileKind.screenShare(4)).isNull()
        assertThat(MatrixRtcTileKind.PERSON.screenShareNumber).isNull()
        assertThat(MatrixRtcTileKind.PERSON.isScreenShare).isFalse()
    }
}
