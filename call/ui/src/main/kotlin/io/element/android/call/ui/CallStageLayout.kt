/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.ui

import androidx.compose.ui.geometry.Rect
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The stage's dimensions and the constants the arrangement is built from, in pixels.
 *
 * Portrait or landscape is the stage's own width against its own height, never the device's
 * orientation, so split screen and a resized window follow (spec 003 R33).
 */
internal data class CallStageMetrics(
    val width: Float,
    val height: Float,
    val gap: Float,
    val margin: Float,
    /**
     * The height the control bar floats over at the bottom of the stage, which the last row scrolls clear of (R44).
     * Lattice: what a layout shows whole keeps clear of it too, whether the bar is shown or not, so nothing moves with the bar.
     */
    val controlsClearance: Float,
    val tileAspect: Float = TILE_ASPECT,
    val columns: Int = PORTRAIT_COLUMNS,
    val landscapeColumns: Int = LANDSCAPE_COLUMNS,
    val spotlightAspect: Float = SPOTLIGHT_ASPECT,
    /** Pixels per dp, for the sizes a layout states in dp (019 R17). */
    val density: Float = 1f,
    /**
     * Lattice: where the control bar is across the stage, its left and right edges; the whole width unless told. A column
     * beside the spotlight ends above the bar only where the bar is under it.
     */
    val controlsLeft: Float = 0f,
    val controlsRight: Float = Float.POSITIVE_INFINITY,
) {
    val isLandscape: Boolean get() = width > height

    /**
     * Lattice: the height between the margins that the control bar leaves, where a layout puts what it shows whole. On a stage
     * so short that the bar would leave almost nothing, half the height, the bar then covering a part of the tiles.
     */
    val heightAboveControls: Float
        get() = (height - 2 * margin - controlsClearance).coerceAtLeast((height - 2 * margin) * MIN_SHARE_ABOVE_CONTROLS)

    companion object {
        /** A grid tile is 4 wide by 3 high in every orientation and at every call size (R10). */
        const val TILE_ASPECT = 4f / 3f

        /** The spotlight is 16:9 in portrait, the default presentation ratio, so a typical share fits exactly (R13, R15). */
        const val SPOTLIGHT_ASPECT = 16f / 9f
        const val PORTRAIT_COLUMNS = 2

        /** Four fixed columns, width-driven, as the design frames draw it (R32 as contract B4 sharpens it). */
        const val LANDSCAPE_COLUMNS = 4

        private const val MIN_SHARE_ABOVE_CONTROLS = 0.5f
    }
}

/**
 * How the stage places its tiles: `(Input) -> CallStageLayout`. One shipped case, [RankedGrid]; a
 * second is an experiment's business (spec 003, non-goal "layout switcher").
 */
internal fun interface CallStageArrangement {
    fun compute(input: CallStageLayout.Input): CallStageLayout

    companion object {
        /** Spec 003: a two-column 4:3 grid scrolling under a sticky 16:9 spotlight. */
        val RankedGrid: CallStageArrangement = CallStageArrangement(::computeRankedGrid)

        /** Spec 019: at most five tiles, nothing scrolling, ours floating with one or two. */
        val SmallCall: CallStageArrangement = CallStageArrangement(SmallCallLayout::compute)

        /** Every tile the same size, filling the stage, shares shown whole; nothing spotlit. */
        val EqualGrid: CallStageArrangement = CallStageArrangement(EqualGridLayout::compute)

        /** Lattice: one tile large, the others in a strip under it or beside it, as a click on a tile does on the desktop. */
        val Focus: CallStageArrangement = CallStageArrangement(::computeFocus)
    }
}

/**
 * Where everything goes, as a value: one rect per grid tile in content coordinates, the spotlight
 * in viewport coordinates because it is sticky (R27), and what the grid scrolls through.
 *
 * Pure so that it can be tested as arithmetic and so that the composed set, the detail window,
 * the constraints and the harness dump all derive from the same rects rather than each from a
 * layout of its own.
 */
internal data class CallStageLayout(
    /** Grid tiles, in content coordinates: `y` grows with the scroll offset. */
    val tiles: Map<String, Rect>,
    /** Each grid tile's row and column, for the harness dump. */
    val gridPositions: Map<String, GridPosition>,
    /** The spotlight slot in viewport coordinates, or null when nothing is spotlit. */
    val spotlight: Rect?,
    val spotlightTileId: String?,
    /** What the grid scrolls through, including the space the control bar floats over (R44). */
    val contentHeight: Float,
    /** Placed nowhere and given no video: the heroes not currently shown (R24). */
    val hiddenTileIds: Set<String>,
    /** The heroes as a stack and which one is shown, or null with none (R19). */
    val heroStack: HeroStack?,
    /** Our own tile while it floats (019 R2); also in [tiles], at the same rect. */
    val floating: FloatingOwnTile? = null,
    /** The one tile drawn edge to edge behind the bars (019 R4), or null. */
    val fullBleedTileId: String? = null,
    /** Nothing scrolls (019 R30): the stage's scroll is off. */
    val isStatic: Boolean = false,
    /** A share in the grid is shown whole, with bars, rather than cropped to its tile. */
    val fitsShares: Boolean = false,
    /**
     * Lattice: the line of the stage, in viewport coordinates, below which no grid tile is drawn or touched; null for none.
     * Held sideways beside a spotlight or a focused tile, where the control bar reaches under the column, it is the bar's
     * place, shown or not: a tile the column scrolls past is cut there, never drawn under the bar.
     */
    val gridBottom: Float? = null,
    /** Lattice: held sideways, the column beside a spotlight or a focused tile, all of its columns, at the stage's height. */
    val sideColumn: Rect? = null,
) {
    data class Input(
        /**
         * The tiles the grid places, our own first: the order with every hero and the spotlit tile
         * removed (R1, R17). The presenter does that removal, not the arithmetic.
         */
        val gridTileIds: List<String>,
        val spotlightTileId: String?,
        /** Every hero in the model's order, shown or not (R20). */
        val heroIds: List<String>,
        val metrics: CallStageMetrics,
        /** Ours, for a layout that treats it apart (019); null when we are not in the call yet. */
        val own: OwnTileInput? = null,
        /** How far above the stage's top the screen reaches, behind the top bar (019 R4). */
        val topBleed: Float = 0f,
        /**
         * The part of the stage the chrome leaves, which our floating tile stays inside (019 R19; Lattice: the chrome's place,
         * shown or not, so the tile does not move with it). Null is the whole stage.
         */
        val floatingArea: Rect? = null,
        /** The callee a DM call rings: alone, it fills the stage as their tile will, with our tile or before it (030 R15, R16). */
        val ringingTileId: String? = null,
        /** A DM's call: alone in one, our camera-off tile is not shown (030 R17). */
        val isDirect: Boolean = false,
    )

    data class HeroStack(val count: Int, val shownIndex: Int)

    data class GridPosition(val row: Int, val column: Int)

    fun maxScroll(viewportHeight: Float): Float = (contentHeight - viewportHeight).coerceAtLeast(0f)

    companion object {
        val Empty = CallStageLayout(
            tiles = emptyMap(),
            gridPositions = emptyMap(),
            spotlight = null,
            spotlightTileId = null,
            contentHeight = 0f,
            hiddenTileIds = emptySet(),
            heroStack = null,
        )
    }
}

/**
 * How far a grid tile is from the viewport, which is what its video stream is asked to do (R48,
 * R56, R58): [Live] is drawn and asks for its size, [Paused] is composed off screen and keeps its
 * subscription with the sender stopped, [Released] is beyond the band and let go after a linger.
 */
internal enum class CallTileVisibility {
    Live,
    Paused,
    Released,
    ;

    companion object {
        /** A live tile stays live until it is this many viewports past the edge, so a tile bouncing at the edge does not flicker (R58). */
        const val LIVE_HYSTERESIS = 0.5f

        /** Composed and subscribed within this many viewports beyond the visible area (R48). */
        const val BAND_REACH = 1f

        /**
         * @param rect the tile's rect in content coordinates.
         * @param viewport the visible area in the same coordinates: the stage's size at the scroll offset.
         * @param wasLive whether the tile was live before, which widens the edge it leaves through.
         */
        fun forRect(rect: Rect, viewport: Rect, wasLive: Boolean): CallTileVisibility {
            val liveReach = if (wasLive) viewport.height * LIVE_HYSTERESIS else 0f
            return when {
                rect.overlaps(viewport.inflateVertically(liveReach)) -> Live
                rect.overlaps(viewport.inflateVertically(viewport.height * BAND_REACH)) -> Paused
                else -> Released
            }
        }
    }
}

internal fun Rect.inflateVertically(by: Float) = Rect(left, top - by, right, bottom + by)

/** The grid tiles whose rect overlaps [viewport] extended by [reach] above and below, in content coordinates. */
internal fun CallStageLayout.tilesWithin(viewport: Rect, reach: Float): Set<String> {
    val area = viewport.inflateVertically(reach)
    return tiles.filterValues { it.overlaps(area) }.keys
}

private fun computeRankedGrid(input: CallStageLayout.Input): CallStageLayout {
    val metrics = input.metrics
    if (metrics.width <= 0f || metrics.height <= 0f) return CallStageLayout.Empty
    val spotlightTileId = input.spotlightTileId
    val hidden = input.heroIds.filterNot { it == spotlightTileId }.toSet()
    val heroStack = input.heroIds.takeIf { it.isNotEmpty() }?.let { heroes ->
        CallStageLayout.HeroStack(count = heroes.size, shownIndex = heroes.indexOf(spotlightTileId).coerceAtLeast(0))
    }
    val placed = if (spotlightTileId != null) {
        placeWithSpotlight(input.gridTileIds, metrics)
    } else {
        placeWithoutSpotlight(input.gridTileIds, metrics)
    }
    return CallStageLayout(
        tiles = placed.tiles,
        gridPositions = placed.positions,
        spotlight = placed.spotlight,
        spotlightTileId = spotlightTileId,
        contentHeight = placed.contentHeight,
        hiddenTileIds = hidden,
        heroStack = heroStack,
        gridBottom = placed.gridBottom,
        sideColumn = placed.sideColumn,
    )
}

/** Lattice: the strip of a focus holds this many tiles side by side in portrait, and shows this many in landscape. */
internal const val FOCUS_STRIP_TILES = 3

/** Lattice: the focused tile keeps at least this share of the stage's height, however short the stage. */
internal const val FOCUS_MIN_SHARE = 0.5f

/**
 * Lattice: a focus, as on the desktop: the focused tile ([CallStageLayout.Input.spotlightTileId]) large and sticky, the
 * others in a strip of [FOCUS_STRIP_TILES] that scrolls on its own.
 *
 * Portrait: the focused tile is the stage's full width and every bit of its height that one row of the strip, under it,
 * leaves above the control bar; further rows scroll up under it. Landscape: the strip is a column on the trailing side
 * showing three tiles above the control bar, and the focused tile takes the rest, at the full height (see [placeBesideSpotlight]).
 * The strip's tiles are 4:3 like the grid's.
 */
private fun computeFocus(input: CallStageLayout.Input): CallStageLayout {
    val metrics = input.metrics
    val focusedId = input.spotlightTileId ?: return computeRankedGrid(input)
    if (metrics.width <= 0f || metrics.height <= 0f) return CallStageLayout.Empty
    val others = input.gridTileIds.filterNot { it == focusedId }
    val gap = metrics.gap
    val margin = metrics.margin
    val placed = if (metrics.isLandscape) {
        if (others.isEmpty()) {
            Placement(emptyMap(), emptyMap(), Rect(0f, 0f, metrics.width, metrics.height), metrics.height)
        } else {
            placeBesideSpotlight(others, metrics, visibleRows = FOCUS_STRIP_TILES)
        }
    } else {
        val tileWidth = (metrics.width - 2 * margin - (FOCUS_STRIP_TILES - 1) * gap) / FOCUS_STRIP_TILES
        val tileHeight = tileWidth / metrics.tileAspect
        val stripHeight = if (others.isEmpty()) 0f else gap + tileHeight
        val focusHeight = (metrics.height - metrics.controlsClearance - margin - stripHeight)
            .coerceAtLeast(metrics.height * FOCUS_MIN_SHARE)
            .coerceAtMost(metrics.height)
        val rows = placeRows(others, FOCUS_STRIP_TILES, left = margin, top = focusHeight + gap, tileWidth = tileWidth, tileHeight = tileHeight, gap = gap)
        Placement(rows.tiles, rows.positions, Rect(0f, 0f, metrics.width, focusHeight), contentHeight(rows.bottom, metrics))
    }
    return CallStageLayout(
        tiles = placed.tiles,
        gridPositions = placed.positions,
        spotlight = placed.spotlight,
        spotlightTileId = focusedId,
        contentHeight = placed.contentHeight,
        hiddenTileIds = emptySet(),
        heroStack = null,
        gridBottom = placed.gridBottom,
        sideColumn = placed.sideColumn,
    )
}

private data class Placement(
    val tiles: Map<String, Rect>,
    val positions: Map<String, CallStageLayout.GridPosition>,
    val spotlight: Rect?,
    val contentHeight: Float,
    val gridBottom: Float? = null,
    val sideColumn: Rect? = null,
)

/** How many whole tiles the landscape spotlight's column shows (R31). */
internal const val SPOTLIGHT_COLUMN_TILES = 2

/** Lattice: how much of its next tile, as a share of a tile's height, a landscape column that scrolls shows above the control bar. */
internal const val COLUMN_PEEK = 0.3f

/**
 * Portrait: the spotlight is the full stage width, edge to edge, 16:9, at the top (R13, contract
 * B3); the grid's two columns start under it (R26, R44). Landscape: one tile-wide column on the
 * trailing side showing two whole tiles, and the spotlight takes all the width it leaves, the full
 * stage height (R14, R31; Lattice: see [placeBesideSpotlight]). The ordinary grid at any count (R34).
 */
private fun placeWithSpotlight(gridTileIds: List<String>, metrics: CallStageMetrics): Placement {
    val gap = metrics.gap
    val margin = metrics.margin
    return if (metrics.isLandscape) {
        placeBesideSpotlight(gridTileIds, metrics, visibleRows = SPOTLIGHT_COLUMN_TILES)
    } else {
        val spotlight = Rect(0f, 0f, metrics.width, metrics.width / metrics.spotlightAspect)
        val tileWidth = (metrics.width - 2 * margin - (metrics.columns - 1) * gap) / metrics.columns
        val rows = placeRows(
            gridTileIds,
            columns = metrics.columns,
            left = margin,
            top = spotlight.bottom + gap,
            tileWidth = tileWidth,
            tileHeight = tileWidth / metrics.tileAspect,
            gap = gap,
        )
        Placement(rows.tiles, rows.positions, spotlight, contentHeight(rows.bottom, metrics))
    }
}

/**
 * Lattice: held sideways, the spotlight (or a focused tile) and a column showing [visibleRows] whole tiles on its trailing side.
 *
 * What the column shows whole is above the control bar's place, shown or not, so nothing moves when the bar comes and goes. A
 * column with more tiles than it shows scrolls, and its last tile comes clear of the bar at the end (R44). Where the bar is
 * beside the column, the column runs on to the bottom of the stage. Where the bar reaches under it (a narrow stage, push to
 * talk beside the bar), a column that scrolls ends at the bar's place ([CallStageLayout.gridBottom]): a tile it scrolls past
 * is cut there rather than drawn under the bar, and the tiles are a little smaller so that a part of the next one
 * ([COLUMN_PEEK]) shows above the bar; should the smaller column then clear the bar, it runs on to the bottom too.
 *
 * The spotlight is the full height, its picture running under the bar. On a stage wider than the spotlight can use at that
 * height, 16:9, by a column's width or more (a tablet's half in split screen, a wide window), the spotlight keeps that width,
 * a column with more tiles than it shows takes more columns while there is room, and the two are centred together with the
 * usual gap between them, rather than the spotlight's picture in the middle of a wide slot and the column at the far edge.
 * Less than a column's width over, the spotlight keeps it rather than leave a sliver of the stage either side. A column
 * shorter than the room above the bar sits as near the stage's middle as the bar lets it.
 */
private fun placeBesideSpotlight(tileIds: List<String>, metrics: CallStageMetrics, visibleRows: Int): Placement {
    val whole = placeColumn(tileIds, metrics, visibleRows, peeks = false)
    if (!whole.isOverControls(metrics)) return whole
    val peeking = placeColumn(tileIds, metrics, visibleRows, peeks = true)
    if (!peeking.isOverControls(metrics)) return peeking
    return peeking.copy(gridBottom = (2 * metrics.margin + metrics.heightAboveControls).coerceAtMost(metrics.height))
}

/** Lattice: whether the control bar reaches under the side column: the two overlap across the stage. */
private fun Placement.isOverControls(metrics: CallStageMetrics): Boolean {
    val column = sideColumn ?: return false
    return metrics.controlsRight > column.left && metrics.controlsLeft < column.right
}

private fun placeColumn(tileIds: List<String>, metrics: CallStageMetrics, visibleRows: Int, peeks: Boolean): Placement {
    val gap = metrics.gap
    val margin = metrics.margin
    val columnHeight = metrics.heightAboveControls
    val widest = metrics.height * metrics.spotlightAspect
    // How many columns, from the size of tiles that fill the column's height whole.
    val wholeHeight = (columnHeight - (visibleRows - 1) * gap) / visibleRows
    val wholeWidth = wholeHeight * metrics.tileAspect
    val wholeAvailable = metrics.width - margin - wholeWidth - gap
    val isNarrow = wholeAvailable - widest < wholeWidth + gap
    val columns = if (isNarrow) {
        1
    } else {
        val wanted = ceil(tileIds.size / visibleRows.toFloat()).toInt().coerceAtLeast(1)
        1 + min(wanted - 1, floor((wholeAvailable - widest) / (wholeWidth + gap)).toInt())
    }
    val rowCount = ceil(tileIds.size / columns.toFloat()).toInt()
    // Peeking, the whole rows and a part of the next one between the top margin and the bar's place.
    val tileHeight = if (peeks && rowCount > visibleRows) {
        (columnHeight + margin - visibleRows * gap) / (visibleRows + COLUMN_PEEK)
    } else {
        wholeHeight
    }
    val tileWidth = tileHeight * metrics.tileAspect
    val spotlight = if (isNarrow) {
        Rect(0f, 0f, metrics.width - margin - tileWidth - gap, metrics.height)
    } else {
        val groupWidth = widest + columns * (tileWidth + gap)
        val left = (metrics.width - groupWidth) / 2
        Rect(left, 0f, left + widest, metrics.height)
    }
    val blockHeight = (rowCount * (tileHeight + gap) - gap).coerceAtLeast(0f)
    val top = ((metrics.height - blockHeight) / 2).coerceAtMost(margin + columnHeight - blockHeight).coerceAtLeast(margin)
    val left = spotlight.right + gap
    val rows = placeRows(tileIds, columns, left = left, top = top, tileWidth = tileWidth, tileHeight = tileHeight, gap = gap)
    val sideColumn = Rect(left, 0f, left + columns * (tileWidth + gap) - gap, metrics.height)
    return Placement(rows.tiles, rows.positions, spotlight, contentHeight(rows.bottom, metrics), sideColumn = sideColumn)
}

/**
 * No spotlight: the grid, two columns in portrait and four in landscape, width-driven, rows from the
 * top, a partial last row left-aligned (R29 to R32). Calls of up to five tiles are spec 019's layout,
 * so 003's small-call arrangements (R34 to R36) are never reached here.
 *
 * Lattice: in landscape the rows the stage shows end above the control bar, shown or not: the tiles are as large as four
 * columns allow, or smaller where that makes a whole row more fit above the bar (the nearest whole number of rows to what
 * fits at the width-driven size), and the four columns are then centred. Rows past those scroll, the last clear of the bar
 * at the end (R44). The size depends on the stage alone, never on the count.
 */
private fun placeWithoutSpotlight(gridTileIds: List<String>, metrics: CallStageMetrics): Placement {
    val gap = metrics.gap
    val margin = metrics.margin
    val columns = if (metrics.isLandscape) metrics.landscapeColumns else metrics.columns
    val widthDriven = (metrics.width - 2 * margin - (columns - 1) * gap) / columns
    val tileWidth = if (metrics.isLandscape) {
        val area = metrics.heightAboveControls
        val rowsShown = ((area + gap) / (widthDriven / metrics.tileAspect + gap)).roundToInt().coerceAtLeast(1)
        min(widthDriven, (area - (rowsShown - 1) * gap) / rowsShown * metrics.tileAspect)
    } else {
        widthDriven
    }
    val left = if (tileWidth < widthDriven) (metrics.width - columns * tileWidth - (columns - 1) * gap) / 2 else margin
    val rows = placeRows(gridTileIds, columns, left = left, top = margin, tileWidth = tileWidth, tileHeight = tileWidth / metrics.tileAspect, gap = gap)
    return Placement(rows.tiles, rows.positions, null, contentHeight(rows.bottom, metrics))
}

private data class Rows(val tiles: Map<String, Rect>, val positions: Map<String, CallStageLayout.GridPosition>, val bottom: Float)

/** Rows from [top], every tile the same size (R12), a partial last row left-aligned (R29). */
private fun placeRows(
    tileIds: List<String>,
    columns: Int,
    left: Float,
    top: Float,
    tileWidth: Float,
    tileHeight: Float,
    gap: Float,
): Rows {
    val tiles = LinkedHashMap<String, Rect>(tileIds.size)
    val positions = LinkedHashMap<String, CallStageLayout.GridPosition>(tileIds.size)
    tileIds.forEachIndexed { index, tileId ->
        val row = index / columns
        val column = index % columns
        val x = left + column * (tileWidth + gap)
        val y = top + row * (tileHeight + gap)
        tiles[tileId] = Rect(x, y, x + tileWidth, y + tileHeight)
        positions[tileId] = CallStageLayout.GridPosition(row, column)
    }
    val rowCount = ceil(tileIds.size / columns.toFloat()).toInt()
    val bottom = if (rowCount == 0) top else top + rowCount * tileHeight + (rowCount - 1) * gap
    return Rows(tiles, positions, bottom)
}

/** The last row clears the control bar when scrolled to the end (R44); never shorter than the stage. */
private fun contentHeight(lastRowBottom: Float, metrics: CallStageMetrics): Float =
    maxOf(lastRowBottom + metrics.margin + metrics.controlsClearance, metrics.height)
