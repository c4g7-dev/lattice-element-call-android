/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.ui

import androidx.compose.ui.geometry.Rect
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.roundToInt

/**
 * The arrangement `CallStage` animates towards, as arithmetic at the harness viewport (393x734 and
 * its landscape, spec 003 scenarios). Rects are exact and cheap here; a pixel test would only
 * approximate them. Rules cited by ID.
 */
class CallStageLayoutTest {
    @Test
    fun `a grid tile is 4 by 3 in both orientations and every tile is the same size`() {
        for (metrics in listOf(PORTRAIT, LANDSCAPE)) {
            val layout = rankedGrid(gridTiles = aCrowd(9), metrics = metrics)

            // To the hundredth: a centred grid's tiles start at fractions of a pixel, which their widths carry in the last digit.
            val sizes = layout.tiles.values.map { (it.width * 100).roundToInt() to (it.height * 100).roundToInt() }.toSet()
            // R12: one size. R10: 4:3.
            assertThat(sizes).hasSize(1)
            val (width, height) = sizes.single()
            assertThat(width.toFloat() / height).isWithin(TOLERANCE).of(4f / 3f)
        }
    }

    @Test
    fun `portrait has two width-driven columns, rows from the top, a partial last row left-aligned`() {
        val layout = rankedGrid(gridTiles = aCrowd(5), metrics = PORTRAIT)

        val tileWidth = (WIDTH - 2 * MARGIN - GAP) / 2
        val tileHeight = tileWidth * 3 / 4
        // R26, R30: half the grid width less the gap, however much space is left below.
        assertThat(layout.tiles.getValue("t0")).isEqualTo(Rect(MARGIN, MARGIN, MARGIN + tileWidth, MARGIN + tileHeight))
        assertThat(layout.tiles.getValue("t1").left).isWithin(TOLERANCE).of(MARGIN + tileWidth + GAP)
        assertThat(layout.tiles.getValue("t2").top).isWithin(TOLERANCE).of(MARGIN + tileHeight + GAP)
        // R29: the fifth tile is alone on row three, on the left.
        assertThat(layout.tiles.getValue("t4").left).isEqualTo(MARGIN)
        assertThat(layout.tiles.getValue("t4").top).isWithin(TOLERANCE).of(MARGIN + 2 * (tileHeight + GAP))
    }

    @Test
    fun `the portrait spotlight is the full stage width, edge to edge, 16 by 9, and the grid starts under it`() {
        val layout = rankedGrid(gridTiles = aCrowd(6), spotlight = "share", heroes = listOf("share"), metrics = PORTRAIT)

        // R13, contract B3: not inset to the grid's margins, not a fraction of the height.
        assertThat(layout.spotlight).isEqualTo(Rect(0f, 0f, WIDTH, WIDTH * 9 / 16))
        // R44: scrolled to the top, the first row sits directly under the spotlight.
        assertThat(layout.tiles.getValue("t0").top).isWithin(TOLERANCE).of(WIDTH * 9 / 16 + GAP)
        assertThat(layout.tiles.getValue("t0").left).isEqualTo(MARGIN)
        assertThat(layout.spotlightTileId).isEqualTo("share")
    }

    @Test
    fun `in landscape the spotlight takes the width one column leaves, at the full stage height`() {
        val layout = rankedGrid(gridTiles = aCrowd(2), spotlight = "share", heroes = listOf("share"), metrics = LANDSCAPE)

        // Lattice: the two tiles fill the height the controls leave, between the margins.
        val tileHeight = (LANDSCAPE.height - 2 * MARGIN - CLEARANCE - GAP) / 2
        val tileWidth = tileHeight * 4 / 3
        val columnLeft = LANDSCAPE.width - MARGIN - tileWidth
        // R14: all the width the column does not use, full height. Not a 16:9 box centred in the remainder.
        assertIsAbout(layout.spotlight!!, Rect(0f, 0f, columnLeft - GAP, LANDSCAPE.height))
        // R31: one column on the trailing side showing two whole tiles.
        val column = layout.tiles.values.map { it.left }.toSet()
        assertThat(column).hasSize(1)
        assertThat(column.single()).isWithin(TOLERANCE).of(columnLeft)
        assertThat(layout.tiles.getValue("t0").top).isWithin(TOLERANCE).of(MARGIN)
        assertThat(layout.tiles.getValue("t1").bottom).isWithin(TOLERANCE).of(LANDSCAPE.height - CLEARANCE - MARGIN)
    }

    @Test
    fun `Lattice - held sideways a column that scrolls ends at the controls, cut there, with a part of its next tile above them`() {
        val phone = CallStageMetrics(width = 915f, height = 412f, gap = 16f, margin = 16f, controlsClearance = 92f)
        for (metrics in listOf(LANDSCAPE, phone)) {
            val layout = rankedGrid(gridTiles = aCrowd(6), spotlight = "share", heroes = listOf("share"), metrics = metrics)
            val controlsTop = metrics.height - metrics.controlsClearance

            // Drawn and touched only above the control bar's place, shown or not.
            assertThat(layout.gridBottom!!).isWithin(TOLERANCE).of(controlsTop)
            // Two whole tiles above the controls, and the top of the third: smaller tiles than two filling the height.
            val third = layout.tiles.getValue("t2")
            assertThat(layout.tiles.getValue("t1").bottom).isAtMost(controlsTop - metrics.margin + TOLERANCE)
            assertThat(controlsTop - third.top).isWithin(TOLERANCE).of(COLUMN_PEEK * third.height)
            assertThat(layout.tiles.getValue("t0").top).isWithin(TOLERANCE).of(metrics.margin)
            // Every tile the same 4:3 size, the column at the trailing edge, the spotlight edge to edge beside it.
            for (tile in layout.tiles.values) {
                assertThat(tile.width).isWithin(TOLERANCE).of(third.width)
                assertThat(tile.height).isWithin(TOLERANCE).of(third.height)
            }
            assertThat(third.width / third.height).isWithin(TOLERANCE).of(4f / 3f)
            assertThat(third.right).isWithin(TOLERANCE).of(metrics.width - metrics.margin)
            assertThat(layout.spotlight!!.left).isEqualTo(0f)
            assertThat(layout.spotlight.right).isWithin(TOLERANCE).of(third.left - metrics.gap)
            // The last comes clear of the controls at the end of the scroll (R44).
            val last = layout.tiles.getValue("t5")
            assertThat(last.bottom - layout.maxScroll(metrics.height)).isWithin(TOLERANCE).of(controlsTop - metrics.margin)
        }
    }

    @Test
    fun `Lattice - a column that does not scroll keeps its whole tiles, and nothing of it is under the controls`() {
        for (count in 1..2) {
            val layout = rankedGrid(gridTiles = aCrowd(count), spotlight = "share", heroes = listOf("share"), metrics = LANDSCAPE)
            val controlsTop = LANDSCAPE.height - CLEARANCE
            assertThat(layout.gridBottom!!).isWithin(TOLERANCE).of(controlsTop)
            assertThat(layout.tiles.values.maxOf { it.bottom }).isAtMost(controlsTop - MARGIN + TOLERANCE)
            assertThat(layout.maxScroll(LANDSCAPE.height)).isEqualTo(0f)
        }
        // Upright, and without a spotlight, nothing is cut: the grid scrolls under the bar as it always has (R44).
        assertThat(rankedGrid(gridTiles = aCrowd(6), spotlight = "share", heroes = listOf("share"), metrics = PORTRAIT).gridBottom).isNull()
        assertThat(rankedGrid(gridTiles = aCrowd(12), metrics = LANDSCAPE).gridBottom).isNull()
    }

    @Test
    fun `Lattice - on a tablet and a wide stage, with the controls under it, the column that scrolls is cut at them too`() {
        val tablet = CallStageMetrics(width = 1280f, height = 800f, gap = 16f, margin = 16f, controlsClearance = 92f)
        val wide = CallStageMetrics(width = 1280f, height = 400f, gap = 16f, margin = 16f, controlsClearance = 92f)
        for (metrics in listOf(tablet, wide)) {
            val layout = rankedGrid(gridTiles = aCrowd(9), spotlight = "share", heroes = listOf("share"), metrics = metrics)
            val controlsTop = metrics.height - metrics.controlsClearance
            assertThat(layout.gridBottom!!).isWithin(TOLERANCE).of(controlsTop)
            // Every whole row above the controls; the first row past them starts above them by the peek.
            val rows = layout.tiles.values.groupBy { it.top }.keys.sorted()
            val peeking = rows.first { it + layout.tiles.values.first().height > controlsTop - metrics.margin + TOLERANCE }
            assertThat(controlsTop - peeking).isWithin(TOLERANCE).of(COLUMN_PEEK * layout.tiles.values.first().height)
            // The column beside the spotlight, with the usual gap.
            assertThat(layout.tiles.values.minOf { it.left } - layout.spotlight!!.right).isWithin(TOLERANCE).of(metrics.gap)
        }
    }

    @Test
    fun `Lattice - held sideways on a phone, the controls beside the column, it runs to the bottom of the stage uncut`() {
        val phone = aPhone(915f, 412f, barWidth = SIX_BUTTONS)
        val spotlight = rankedGrid(gridTiles = aCrowd(6), spotlight = "share", heroes = listOf("share"), metrics = phone)
        val focused = focus(focused = "t0", gridTiles = aCrowd(6), metrics = phone)
        for ((layout, shown) in listOf(spotlight to 2, focused to 3)) {
            val controlsTop = phone.height - phone.controlsClearance
            // Nothing cut: the bar is left of the column.
            assertThat(layout.gridBottom).isNull()
            assertThat(layout.tiles.values.minOf { it.left }).isGreaterThan(phone.controlsRight)
            // Whole tiles filling the room above the bar's place, as many as the column shows; the next below them, whole too.
            val column = layout.tiles.values.sortedBy { it.top }
            assertThat(column.first().top).isWithin(TOLERANCE).of(phone.margin)
            assertThat(column[shown - 1].bottom).isWithin(TOLERANCE).of(controlsTop - phone.margin)
            assertThat(column[shown].top).isWithin(TOLERANCE).of(column[shown - 1].bottom + phone.gap)
            assertThat(column[shown].height).isWithin(TOLERANCE).of(column.first().height)
        }
    }

    @Test
    fun `Lattice - where only the whole tiles' column reaches over the controls, it takes smaller tiles clear of them, uncut`() {
        // A 915 by 412 phone with push to talk beside the bar: the bar ends a little right of where whole tiles would start.
        val phone = aPhone(915f, 412f, barWidth = SIX_BUTTONS + PUSH_TO_TALK_BESIDE)
        val layout = rankedGrid(gridTiles = aCrowd(6), spotlight = "share", heroes = listOf("share"), metrics = phone)
        val controlsTop = phone.height - phone.controlsClearance

        assertThat(layout.gridBottom).isNull()
        assertThat(layout.tiles.values.minOf { it.left }).isAtLeast(phone.controlsRight)
        // The peeking column's tiles: two whole above the bar's place and the top of the third, which then runs on.
        val third = layout.tiles.getValue("t2")
        assertThat(controlsTop - third.top).isWithin(TOLERANCE).of(COLUMN_PEEK * third.height)
        assertThat(layout.tiles.getValue("t1").bottom).isAtMost(controlsTop - phone.margin + TOLERANCE)
    }

    @Test
    fun `Lattice - on a narrow phone with the controls under the column, it ends at them, cut there`() {
        // 640 by 360 with push to talk beside the bar, and 600 by 360 without: the bar is under the column either way.
        val withPushToTalk = aPhone(640f, 360f, barWidth = SIX_BUTTONS + PUSH_TO_TALK_BESIDE)
        val narrower = aPhone(600f, 360f, barWidth = SIX_BUTTONS)
        for (phone in listOf(withPushToTalk, narrower)) {
            val controlsTop = phone.height - phone.controlsClearance
            val layout = rankedGrid(gridTiles = aCrowd(6), spotlight = "share", heroes = listOf("share"), metrics = phone)
            assertThat(layout.tiles.values.minOf { it.left }).isLessThan(phone.controlsRight)
            assertThat(layout.gridBottom!!).isWithin(TOLERANCE).of(controlsTop)
            val third = layout.tiles.getValue("t2")
            assertThat(controlsTop - third.top).isWithin(TOLERANCE).of(COLUMN_PEEK * third.height)
        }
        val focused = focus(focused = "t0", gridTiles = aCrowd(6), metrics = withPushToTalk)
        assertThat(focused.gridBottom!!).isWithin(TOLERANCE).of(withPushToTalk.height - withPushToTalk.controlsClearance)
    }

    @Test
    fun `Lattice - on a tablet the column runs to the bottom beside the controls, and is cut where push to talk takes it under`() {
        val tablet = aPhone(1280f, 800f, barWidth = SIX_BUTTONS)
        val layout = rankedGrid(gridTiles = aCrowd(9), spotlight = "share", heroes = listOf("share"), metrics = tablet)
        assertThat(layout.gridBottom).isNull()
        assertThat(layout.tiles.values.minOf { it.left }).isGreaterThan(tablet.controlsRight)
        assertThat(layout.tiles.getValue("t1").bottom).isWithin(TOLERANCE).of(tablet.height - tablet.controlsClearance - tablet.margin)

        val withPushToTalk = aPhone(1280f, 800f, barWidth = SIX_BUTTONS + PUSH_TO_TALK_BESIDE)
        val cut = rankedGrid(gridTiles = aCrowd(9), spotlight = "share", heroes = listOf("share"), metrics = withPushToTalk)
        assertThat(cut.gridBottom!!).isWithin(TOLERANCE).of(withPushToTalk.height - withPushToTalk.controlsClearance)
    }

    @Test
    fun `Lattice - the side column is where its tiles are, at the stage's height, and only beside a spotlight`() {
        val phone = aPhone(915f, 412f, barWidth = SIX_BUTTONS)
        val layout = rankedGrid(gridTiles = aCrowd(6), spotlight = "share", heroes = listOf("share"), metrics = phone)
        val column = layout.sideColumn!!
        assertThat(column.left).isWithin(TOLERANCE).of(layout.tiles.values.minOf { it.left })
        assertThat(column.right).isWithin(TOLERANCE).of(layout.tiles.values.maxOf { it.right })
        assertThat(column.top).isEqualTo(0f)
        assertThat(column.bottom).isEqualTo(phone.height)
        assertThat(rankedGrid(gridTiles = aCrowd(6), spotlight = "share", heroes = listOf("share"), metrics = PORTRAIT).sideColumn).isNull()
        assertThat(rankedGrid(gridTiles = aCrowd(12), metrics = LANDSCAPE).sideColumn).isNull()
    }

    @Test
    fun `Lattice - held sideways, the second tile of the column and its name are clear of the controls, shown or not`() {
        // The harness's landscape and a phone's: what the column shows whole ends above the control bar's place.
        val phone = CallStageMetrics(width = 915f, height = 412f, gap = 16f, margin = 16f, controlsClearance = 92f)
        for (metrics in listOf(LANDSCAPE, phone)) {
            val layout = rankedGrid(gridTiles = aCrowd(4), spotlight = "share", heroes = listOf("share"), metrics = metrics)

            val controlsTop = metrics.height - metrics.controlsClearance
            assertThat(layout.tiles.getValue("t1").bottom).isAtMost(controlsTop - metrics.margin + TOLERANCE)
            // The third scrolls, and comes clear of the controls at the end (R44).
            val third = layout.tiles.getValue("t2")
            assertThat(third.bottom - layout.maxScroll(metrics.height)).isAtMost(controlsTop - metrics.margin + TOLERANCE)
        }
    }

    @Test
    fun `in landscape without a spotlight the grid is four fixed columns`() {
        val layout = rankedGrid(gridTiles = aCrowd(9), metrics = LANDSCAPE)

        // R32 as contract B4 sharpens it. Lattice: two rows fit above the controls once the tiles are a little smaller than the
        // four columns' width would make them, so they are, and the four columns are centred.
        val tileHeight = (LANDSCAPE.height - 2 * MARGIN - CLEARANCE - GAP) / 2
        val tileWidth = tileHeight * 4 / 3
        assertThat(tileWidth).isLessThan((LANDSCAPE.width - 2 * MARGIN - 3 * GAP) / 4)
        val left = (LANDSCAPE.width - 4 * tileWidth - 3 * GAP) / 2
        assertThat(layout.tiles.values.map { it.left }.toSet()).hasSize(4)
        assertThat(layout.tiles.getValue("t0").left).isWithin(TOLERANCE).of(left)
        assertThat(layout.tiles.getValue("t3").left).isWithin(TOLERANCE).of(left + 3 * (tileWidth + GAP))
        assertThat(layout.tiles.getValue("t4").top).isWithin(TOLERANCE).of(MARGIN + tileHeight + GAP)
        assertThat(layout.tiles.getValue("t7").bottom).isWithin(TOLERANCE).of(LANDSCAPE.height - CLEARANCE - MARGIN)
        assertThat(layout.tiles.getValue("t8").left).isWithin(TOLERANCE).of(left)
    }

    @Test
    fun `Lattice - in landscape the grid keeps the four columns' width where fewer rows are nearer what fits above the controls`() {
        // 640 by 360: two rows of the width-driven size fit above the controls; a third would need tiles a third smaller.
        val phone = CallStageMetrics(width = 640f, height = 360f, gap = 16f, margin = 16f, controlsClearance = 92f)
        val layout = rankedGrid(gridTiles = aCrowd(12), metrics = phone)

        val tileWidth = (640f - 2 * 16f - 3 * 16f) / 4
        assertIsAbout(layout.tiles.getValue("t0"), Rect(16f, 16f, 16f + tileWidth, 16f + tileWidth * 3 / 4))
        assertThat(layout.tiles.getValue("t7").bottom).isAtMost(360f - 92f - 16f)
        // The size is the stage's, not the count's (R47).
        assertThat(rankedGrid(gridTiles = aCrowd(6), metrics = LANDSCAPE).tiles.getValue("t0"))
            .isEqualTo(rankedGrid(gridTiles = aCrowd(30), metrics = LANDSCAPE).tiles.getValue("t0"))
    }

    @Test
    fun `Lattice - on a stage wider than the spotlight can use, the spotlight and the column are centred together`() {
        // A tablet's half in split screen: 16:9 at the full height is far narrower than what the column leaves.
        val wide = CallStageMetrics(width = 1280f, height = 400f, gap = 16f, margin = 16f, controlsClearance = 92f)
        val layout = rankedGrid(gridTiles = aCrowd(2), spotlight = "share", heroes = listOf("share"), metrics = wide)

        val tileHeight = (400f - 2 * 16f - 92f - 16f) / 2
        val tileWidth = tileHeight * 4 / 3
        val spotlight = layout.spotlight!!
        assertThat(spotlight.width).isWithin(TOLERANCE).of(400f * 16 / 9)
        assertThat(spotlight.height).isEqualTo(400f)
        val column = layout.tiles.getValue("t0")
        // The usual gap between the two, and as much room on either side of them.
        assertThat(column.left - spotlight.right).isWithin(TOLERANCE).of(16f)
        assertThat(spotlight.left).isWithin(TOLERANCE).of(1280f - column.right)
        assertThat(column.width).isWithin(TOLERANCE).of(tileWidth)
        assertThat(layout.tiles.getValue("t1").left).isWithin(TOLERANCE).of(column.left)
        assertThat(layout.tiles.getValue("t1").bottom).isWithin(TOLERANCE).of(400f - 92f - 16f)
    }

    @Test
    fun `Lattice - on a wide stage a column with more tiles than it shows takes more columns while there is room`() {
        val wide = CallStageMetrics(width = 1280f, height = 400f, gap = 16f, margin = 16f, controlsClearance = 92f)
        val layout = rankedGrid(gridTiles = aCrowd(4), spotlight = "share", heroes = listOf("share"), metrics = wide)

        // Four tiles at two a column want two columns, and the width the spotlight cannot use holds them: nothing scrolls.
        assertThat(layout.gridPositions.values.maxOf { it.column }).isEqualTo(1)
        assertThat(layout.gridPositions.values.maxOf { it.row }).isEqualTo(1)
        assertThat(layout.maxScroll(400f)).isEqualTo(0f)
        // Six would want three; there is room for two, and the third row scrolls.
        val six = rankedGrid(gridTiles = aCrowd(6), spotlight = "share", heroes = listOf("share"), metrics = wide)
        assertThat(six.gridPositions.values.maxOf { it.column }).isEqualTo(1)
        assertThat(six.maxScroll(400f)).isGreaterThan(0f)
        val spotlight = layout.spotlight!!
        val right = layout.tiles.values.maxOf { it.right }
        assertThat(spotlight.left).isWithin(TOLERANCE).of(1280f - right)
        // Nothing overlaps the spotlight or another tile.
        val rects = layout.tiles.values.toList() + spotlight
        for (i in rects.indices) for (j in i + 1 until rects.size) assertThat(rects[i].deflate(TOLERANCE).overlaps(rects[j])).isFalse()
    }

    @Test
    fun `Lattice - a phone and a tablet held sideways keep the spotlight edge to edge`() {
        val phone = CallStageMetrics(width = 915f, height = 412f, gap = 16f, margin = 16f, controlsClearance = 92f)
        val tablet = CallStageMetrics(width = 1280f, height = 800f, gap = 16f, margin = 16f, controlsClearance = 92f)
        for (metrics in listOf(LANDSCAPE, phone, tablet)) {
            val layout = rankedGrid(gridTiles = aCrowd(4), spotlight = "share", heroes = listOf("share"), metrics = metrics)

            assertThat(layout.spotlight!!.left).isEqualTo(0f)
            assertThat(layout.tiles.getValue("t0").right).isWithin(TOLERANCE).of(metrics.width - metrics.margin)
        }
        // A focus's narrower column leaves the phone's focused tile a little wider than 16:9: less than a column over, so
        // it keeps the width rather than leave a sliver of the stage either side.
        val focused = focus(focused = "t0", gridTiles = aCrowd(5), metrics = phone).spotlight!!
        assertThat(focused.width).isGreaterThan(412f * 16 / 9)
        assertThat(focused.left).isEqualTo(0f)
    }

    @Test
    fun `Lattice - a column shorter than the room above the controls sits as near the middle as they let it`() {
        val layout = rankedGrid(gridTiles = aCrowd(1), spotlight = "share", heroes = listOf("share"), metrics = LANDSCAPE)

        // Centred on the stage, which leaves it clear of the controls.
        assertThat(layout.tiles.getValue("t0").center.y).isWithin(TOLERANCE).of(LANDSCAPE.height / 2)
        // Lower, centring would put its bottom under the controls, so it ends right above them.
        val low = LANDSCAPE.copy(height = 360f)
        val tile = rankedGrid(gridTiles = aCrowd(1), spotlight = "share", heroes = listOf("share"), metrics = low).tiles.getValue("t0")
        assertThat(tile.bottom).isWithin(TOLERANCE).of(360f - CLEARANCE - MARGIN)
        val tall = LANDSCAPE.copy(height = 600f, width = 1000f)
        val centred = rankedGrid(gridTiles = aCrowd(1), spotlight = "share", heroes = listOf("share"), metrics = tall).tiles.getValue("t0")
        assertThat(centred.center.y).isWithin(TOLERANCE).of(300f)
    }

    @Test
    fun `Lattice - on a stage too short for the controls the tiles keep half its height`() {
        val short = LANDSCAPE.copy(height = 200f)

        assertThat(short.heightAboveControls).isWithin(TOLERANCE).of((200f - 2 * MARGIN) / 2)
        assertThat(LANDSCAPE.heightAboveControls).isWithin(TOLERANCE).of(LANDSCAPE.height - 2 * MARGIN - CLEARANCE)
    }

    @Test
    fun `a few tiles without a spotlight are the ordinary grid, the small call being spec 019's`() {
        val layout = rankedGrid(gridTiles = listOf("own", "b", "c"), metrics = PORTRAIT)

        val tileWidth = (WIDTH - 2 * MARGIN - GAP) / 2
        assertThat(layout.tiles.getValue("own")).isEqualTo(Rect(MARGIN, MARGIN, MARGIN + tileWidth, MARGIN + tileWidth * 3 / 4))
        assertThat(layout.tiles.getValue("c").left).isEqualTo(MARGIN)
    }

    @Test
    fun `with a spotlight the ordinary grid is used at any count`() {
        // R34: two tiles under a spotlight are a grid row, not the shared-stage pair.
        val layout = rankedGrid(gridTiles = listOf("own", "b"), spotlight = "share", heroes = listOf("share"), metrics = PORTRAIT)

        val tileWidth = (WIDTH - 2 * MARGIN - GAP) / 2
        assertThat(layout.tiles.getValue("own").width).isWithin(TOLERANCE).of(tileWidth)
        assertThat(layout.tiles.getValue("b").top).isWithin(TOLERANCE).of(layout.tiles.getValue("own").top)
    }

    @Test
    fun `a hero that is not shown is hidden and the stack says which one is`() {
        val layout = rankedGrid(gridTiles = aCrowd(4), spotlight = "m", heroes = listOf("a", "m"), metrics = PORTRAIT)

        // R24, R19: not drawn, not in the grid; shown by identity at its position in the stack.
        assertThat(layout.hiddenTileIds).containsExactly("a")
        assertThat(layout.tiles.keys).doesNotContain("a")
        assertThat(layout.heroStack).isEqualTo(CallStageLayout.HeroStack(count = 2, shownIndex = 1))
    }

    @Test
    fun `the content height clears the control bar and is never shorter than the stage`() {
        val short = rankedGrid(gridTiles = aCrowd(2), spotlight = "share", heroes = listOf("share"), metrics = PORTRAIT)
        assertThat(short.contentHeight).isEqualTo(HEIGHT)

        val long = rankedGrid(gridTiles = aCrowd(20), metrics = PORTRAIT)
        val lastRowBottom = long.tiles.values.maxOf { it.bottom }
        // R44: scrolled to the end the last row's bottom is at the stage's height less the clearance.
        assertThat(long.contentHeight).isWithin(TOLERANCE).of(lastRowBottom + MARGIN + CLEARANCE)
        assertThat(long.maxScroll(HEIGHT)).isWithin(TOLERANCE).of(lastRowBottom + MARGIN + CLEARANCE - HEIGHT)
    }

    @Test
    fun `two hundred tiles do not overlap and the arrangement does not depend on the count`() {
        val layout = rankedGrid(gridTiles = aCrowd(200), spotlight = "share", heroes = listOf("share"), metrics = PORTRAIT)

        val rects = layout.tiles.values.toList()
        assertThat(rects).hasSize(200)
        for (i in rects.indices) {
            for (j in i + 1 until rects.size) {
                assertThat(rects[i].overlaps(rects[j])).isFalse()
            }
        }
        // R47: the first rows are where they are with twelve tiles too.
        val twelve = rankedGrid(gridTiles = aCrowd(12), spotlight = "share", heroes = listOf("share"), metrics = PORTRAIT)
        assertThat(layout.tiles.getValue("t7")).isEqualTo(twelve.tiles.getValue("t7"))
    }

    @Test
    fun `a stage with no size places nothing`() {
        assertThat(rankedGrid(gridTiles = aCrowd(3), metrics = PORTRAIT.copy(width = 0f, height = 0f))).isEqualTo(CallStageLayout.Empty)
    }

    @Test
    fun `visibility is live in the viewport, paused within a viewport of it, released beyond`() {
        val viewport = Rect(0f, 1000f, WIDTH, 1000f + HEIGHT)
        val inView = Rect(0f, 1200f, 100f, 1300f)
        val justAbove = Rect(0f, 500f, 100f, 600f)
        val farAbove = Rect(0f, 0f, 100f, 100f)

        // R48: one viewport beyond the visible area receives no picture.
        assertThat(CallTileVisibility.forRect(inView, viewport, wasLive = false)).isEqualTo(CallTileVisibility.Live)
        assertThat(CallTileVisibility.forRect(justAbove, viewport, wasLive = false)).isEqualTo(CallTileVisibility.Paused)
        assertThat(CallTileVisibility.forRect(farAbove, viewport, wasLive = false)).isEqualTo(CallTileVisibility.Released)
    }

    @Test
    fun `a live tile stays live until half a viewport past the edge`() {
        val viewport = Rect(0f, 1000f, WIDTH, 1000f + HEIGHT)
        val justAbove = Rect(0f, 800f, 100f, 900f)
        val wellAbove = Rect(0f, 400f, 100f, 500f)

        // R58: a tile bouncing at the edge does not flip its stream on every bounce.
        assertThat(CallTileVisibility.forRect(justAbove, viewport, wasLive = true)).isEqualTo(CallTileVisibility.Live)
        assertThat(CallTileVisibility.forRect(justAbove, viewport, wasLive = false)).isEqualTo(CallTileVisibility.Paused)
        assertThat(CallTileVisibility.forRect(wellAbove, viewport, wasLive = true)).isEqualTo(CallTileVisibility.Paused)
    }

    @Test
    fun `Lattice - a focused tile takes the width and all the height one row of the strip leaves above the controls`() {
        val layout = focus(focused = "t2", gridTiles = aCrowd(6), metrics = PORTRAIT)

        val tileWidth = (WIDTH - 2 * MARGIN - 2 * GAP) / 3
        val tileHeight = tileWidth * 3 / 4
        val focusHeight = HEIGHT - CLEARANCE - MARGIN - GAP - tileHeight
        assertThat(layout.spotlightTileId).isEqualTo("t2")
        assertThat(layout.spotlight).isEqualTo(Rect(0f, 0f, WIDTH, focusHeight))
        // The others, three to a row, the first row right under it; nothing of the focused tile in the strip, nothing hidden.
        assertThat(layout.tiles.keys).containsExactly("t0", "t1", "t3", "t4", "t5").inOrder()
        assertThat(layout.hiddenTileIds).isEmpty()
        assertThat(layout.tiles.getValue("t0").top).isWithin(TOLERANCE).of(focusHeight + GAP)
        assertThat(layout.tiles.getValue("t0").width).isWithin(TOLERANCE).of(tileWidth)
        assertThat(layout.tiles.getValue("t1").left).isWithin(TOLERANCE).of(MARGIN + tileWidth + GAP)
        assertThat(layout.tiles.getValue("t4").top).isWithin(TOLERANCE).of(focusHeight + GAP + tileHeight + GAP)
        // One row fits without scrolling; the second scrolls up under the focused tile.
        assertThat(focus(focused = "t0", gridTiles = aCrowd(4), metrics = PORTRAIT).maxScroll(HEIGHT)).isWithin(TOLERANCE).of(0f)
        assertThat(layout.maxScroll(HEIGHT)).isWithin(TOLERANCE).of(tileHeight + GAP)
    }

    @Test
    fun `Lattice - held sideways the strip is a column of three on the trailing side, and the focused tile has the rest`() {
        val layout = focus(focused = "t0", gridTiles = aCrowd(4), metrics = LANDSCAPE)

        // Three tiles in the height the controls leave.
        val tileHeight = (WIDTH - 2 * MARGIN - CLEARANCE - 2 * GAP) / 3
        val tileWidth = tileHeight * 4 / 3
        val columnLeft = HEIGHT - MARGIN - tileWidth
        assertIsAbout(layout.spotlight!!, Rect(0f, 0f, columnLeft - GAP, WIDTH))
        assertThat(layout.tiles.values.map { it.left }.toSet()).hasSize(1)
        assertThat(layout.tiles.getValue("t1").left).isWithin(TOLERANCE).of(columnLeft)
        assertThat(layout.tiles.getValue("t1").top).isEqualTo(MARGIN)
        assertThat(layout.tiles.getValue("t2").top).isWithin(TOLERANCE).of(MARGIN + tileHeight + GAP)
        assertThat(layout.tiles.getValue("t3").bottom).isWithin(TOLERANCE).of(WIDTH - CLEARANCE - MARGIN)
        // Lattice: a fourth makes the column scroll, cut at the controls, with the top of the fourth above them.
        val longer = focus(focused = "t0", gridTiles = aCrowd(5), metrics = LANDSCAPE)
        val fourth = longer.tiles.getValue("t4")
        assertThat(longer.gridBottom!!).isWithin(TOLERANCE).of(WIDTH - CLEARANCE)
        assertThat(WIDTH - CLEARANCE - fourth.top).isWithin(TOLERANCE).of(COLUMN_PEEK * fourth.height)
        // Alone, the focused tile is the whole stage.
        assertThat(focus(focused = "t0", gridTiles = aCrowd(1), metrics = LANDSCAPE).spotlight).isEqualTo(Rect(0f, 0f, HEIGHT, WIDTH))
    }

    @Test
    fun `Lattice - a short stage leaves the focused tile half its height at least`() {
        val short = PORTRAIT.copy(width = 280f, height = 300f)
        val layout = focus(focused = "t0", gridTiles = aCrowd(3), metrics = short)

        assertThat(layout.spotlight!!.height).isWithin(TOLERANCE).of(150f)
    }

    private fun focus(focused: String, gridTiles: List<String>, metrics: CallStageMetrics) = CallStageArrangement.Focus.compute(
        CallStageLayout.Input(gridTileIds = gridTiles, spotlightTileId = focused, heroIds = emptyList(), metrics = metrics),
    )

    private fun rankedGrid(
        gridTiles: List<String>,
        spotlight: String? = null,
        heroes: List<String> = emptyList(),
        metrics: CallStageMetrics,
    ) = CallStageArrangement.RankedGrid.compute(
        CallStageLayout.Input(gridTileIds = gridTiles, spotlightTileId = spotlight, heroIds = heroes, metrics = metrics),
    )

    private fun aCrowd(size: Int) = List(size) { "t$it" }

    /** Lattice: a phone's or a tablet's stage in dp, as the app's, with a control bar [barWidth] wide centred on it. */
    private fun aPhone(width: Float, height: Float, barWidth: Float) = CallStageMetrics(
        width = width,
        height = height,
        gap = 16f,
        margin = 16f,
        controlsClearance = 92f,
        controlsLeft = (width - barWidth) / 2,
        controlsRight = (width + barWidth) / 2,
    )

    private fun assertIsAbout(actual: Rect, expected: Rect) {
        assertThat(actual.left).isWithin(TOLERANCE).of(expected.left)
        assertThat(actual.top).isWithin(TOLERANCE).of(expected.top)
        assertThat(actual.right).isWithin(TOLERANCE).of(expected.right)
        assertThat(actual.bottom).isWithin(TOLERANCE).of(expected.bottom)
    }

    private companion object {
        const val WIDTH = 393f
        const val HEIGHT = 734f
        const val GAP = 8f
        const val MARGIN = 8f

        /** The harness viewport's bottom inset plus the control bar: `393x734 bottom 34`, bar 88. */
        const val CLEARANCE = 88f + 34f
        const val TOLERANCE = 0.01f

        /** Lattice: the control bar's pill with its fifth control, and push to talk's button beside it (controlsBarWidth). */
        const val SIX_BUTTONS = 6 * 48f + 5 * 8f + 2 * 8f
        const val PUSH_TO_TALK_BESIDE = 12f + 168f
        val PORTRAIT = CallStageMetrics(width = WIDTH, height = HEIGHT, gap = GAP, margin = MARGIN, controlsClearance = CLEARANCE)
        val LANDSCAPE = PORTRAIT.copy(width = HEIGHT, height = WIDTH)
    }
}
