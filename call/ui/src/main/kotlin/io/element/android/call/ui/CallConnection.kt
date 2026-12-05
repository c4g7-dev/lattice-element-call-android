/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.call.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import io.element.android.call.api.ElementCallConnection
import io.element.android.call.api.ElementCallConnectionQuality
import io.element.android.call.api.ElementCallConnectionStats
import io.element.android.call.api.ElementCallInterruption
import io.element.android.call.api.ElementCallVideoSend
import io.element.android.call.api.rtc.MatrixRtcConnectionState
import io.element.android.call.api.rtc.MatrixRtcQualityLimitation
import io.element.android.call.api.rtc.MatrixRtcVideoCodec
import io.element.android.call.ui.preview.ElementCallPreview
import io.element.android.call.ui.preview.PreviewsDayNight
import io.element.android.call.ui.theme.ElementCallTheme
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sin

/** Lattice: what the signal bars show: the connection's quality, or that it is being re-established. As on the desktop. */
enum class CallSignalLevel(internal val lit: Int) {
    GOOD(lit = 3),
    FAIR(lit = 2),
    POOR(lit = 1),
    RECONNECTING(lit = 1),
}

/**
 * The bars' level, or null where they are not shown: before the call is connected. A call whose connection was not measured
 * yet is connected, which is all that is known: all bars, as on the desktop.
 */
internal fun signalLevelOf(
    connection: ElementCallConnection,
    interruptions: List<ElementCallInterruption>,
    ownConnection: MatrixRtcConnectionState?,
    stats: ElementCallConnectionStats?,
): CallSignalLevel? {
    if (connection != ElementCallConnection.Connected) return null
    if (ElementCallInterruption.OwnMedia in interruptions || ownConnection == MatrixRtcConnectionState.RECONNECTING) {
        return CallSignalLevel.RECONNECTING
    }
    return when (stats?.quality) {
        ElementCallConnectionQuality.FAIR -> CallSignalLevel.FAIR
        ElementCallConnectionQuality.POOR -> CallSignalLevel.POOR
        ElementCallConnectionQuality.GOOD, null -> CallSignalLevel.GOOD
    }
}

/** Amber, as the desktop's fair bars: the palette has no warning colour of its own. */
private val FAIR_COLOR = Color(0xFFD9A400)

@Composable
private fun CallSignalLevel.color(): Color = when (this) {
    CallSignalLevel.GOOD -> ElementCallTheme.colors.iconAccent
    CallSignalLevel.FAIR -> FAIR_COLOR
    CallSignalLevel.POOR, CallSignalLevel.RECONNECTING -> ElementCallTheme.colors.iconCritical
}

@Composable
private fun CallSignalLevel.label(isJudged: Boolean): String = stringResource(
    when (this) {
        CallSignalLevel.GOOD -> if (isJudged) R.string.element_call_connection_good else R.string.element_call_connection_connected
        CallSignalLevel.FAIR -> R.string.element_call_connection_fair
        CallSignalLevel.POOR -> R.string.element_call_connection_poor
        CallSignalLevel.RECONNECTING -> R.string.element_call_connection_reconnecting
    }
)

/** Three bars, rising: all of them lit for a good connection, two for a fair one, one for a poor or a lost one. */
@Composable
internal fun CallSignalBars(level: CallSignalLevel, modifier: Modifier = Modifier) {
    val color = level.color()
    Canvas(modifier = modifier.size(18.dp)) {
        // The desktop's 18-unit drawing, at this size.
        val unit = size.minDimension / 18f
        for (bar in 0 until 3) {
            drawRoundRect(
                color = color,
                alpha = if (bar < level.lit) 1f else 0.28f,
                topLeft = Offset((2 + bar * 5) * unit, (11 - bar * 4) * unit),
                size = Size(3.5f * unit, (5 + bar * 4) * unit),
                cornerRadius = CornerRadius(1f * unit),
            )
        }
    }
}

/** The bars in the top bar, which open the connection's card. */
@Composable
internal fun CallSignalBarsButton(level: CallSignalLevel, isJudged: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val description = stringResource(R.string.element_call_connection_a11y_show, level.label(isJudged))
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = description }
            .testTag(ElementCallTestTags.SIGNAL_BARS),
    ) {
        CallSignalBars(level = level)
    }
}

/** The connection's card, in a sheet over the call. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ElementCallConnectionSheet(state: ElementCallScreenState) {
    ModalBottomSheet(
        onDismissRequest = { state.eventSink(ElementCallScreenEvent.DismissSheet) },
        sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden),
        // Painted from this component's palette, as the other sheets are, never the host's theme.
        containerColor = ElementCallTheme.colors.bgSubtlePrimary,
        contentColor = ElementCallTheme.colors.textPrimary,
        modifier = Modifier.testTag(ElementCallTestTags.CONNECTION_SHEET),
    ) {
        ElementCallConnectionCard(
            level = state.signalLevel ?: CallSignalLevel.GOOD,
            stats = state.connectionStats,
            modifier = Modifier.navigationBarsPadding().padding(bottom = 8.dp),
        )
    }
}

private val TabularNumbers = TextStyle(fontFeatureSettings = "tnum")

/**
 * What the desktop's connection card tells, as far as this stack can measure it: the level, the ping now and over the last
 * minute, what is lost of what we receive, the jitter of the voices we hear, the server, whether the media is encrypted
 * end to end, and what our camera and our screen send.
 */
@Composable
internal fun ElementCallConnectionCard(level: CallSignalLevel, stats: ElementCallConnectionStats?, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)) {
            Text(
                text = stringResource(R.string.element_call_connection_title),
                style = ElementCallTheme.typography.headingMdBold,
                color = ElementCallTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            CallSignalBars(level = level)
            Text(
                text = level.label(isJudged = stats != null),
                style = ElementCallTheme.typography.bodyMdMedium,
                color = ElementCallTheme.colors.textPrimary,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
        if (stats == null) {
            Text(
                text = stringResource(R.string.element_call_connection_measuring),
                style = ElementCallTheme.typography.bodyMdRegular,
                color = ElementCallTheme.colors.textSecondary,
                modifier = Modifier.padding(bottom = 12.dp),
            )
            return@Column
        }
        PingLine(stats)
        if (stats.pingHistory.any { it != null }) PingGraph(history = stats.pingHistory, modifier = Modifier.padding(top = 8.dp))
        ConnectionRows(stats, modifier = Modifier.padding(top = 12.dp, bottom = 12.dp))
    }
}

@Composable
private fun PingLine(stats: ElementCallConnectionStats) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            text = stringResource(R.string.element_call_connection_ping),
            style = ElementCallTheme.typography.bodyMdRegular,
            color = ElementCallTheme.colors.textSecondary,
        )
        Text(
            text = stats.pingMs?.let { stringResource(R.string.element_call_connection_ms, it) } ?: "–",
            style = ElementCallTheme.typography.bodyLgMedium.merge(TabularNumbers),
            color = ElementCallTheme.colors.textPrimary,
            modifier = Modifier.padding(start = 8.dp),
        )
        Spacer(modifier = Modifier.weight(1f))
        stats.averagePingMs?.let { average ->
            Text(
                text = stringResource(R.string.element_call_connection_average, stringResource(R.string.element_call_connection_ms, average)),
                style = ElementCallTheme.typography.bodyXsRegular.merge(TabularNumbers),
                color = ElementCallTheme.colors.textSecondary,
            )
        }
    }
}

/** The least the graph's scale goes up to, so that a steady 20 ms is a low line and not a full one. */
private const val GRAPH_MIN_SCALE_MS = 80f

/**
 * The pings of the last minute as a line over a faint area, run by run: a gap in the pings is a gap in the line. A finger on
 * it reads a second off, as the desktop's pointer does.
 */
@Composable
private fun PingGraph(history: ImmutableList<Int?>, modifier: Modifier = Modifier) {
    val last = history.size - 1
    var pointed by remember { mutableStateOf<Int?>(null) }
    val accent = LatticeMotion.ACCENT
    val floor = ElementCallTheme.colors.borderControl
    val crosshair = ElementCallTheme.colors.textSecondary
    val label = stringResource(R.string.element_call_connection_graph_label)
    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .semantics { contentDescription = label }
                .pointerInput(last) {
                    fun indexAt(x: Float) = if (last < 1) 0 else (x / size.width * last).roundToInt().coerceIn(0, last)
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        pointed = indexAt(down.position.x)
                        var change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                        while (change != null && change.pressed) {
                            pointed = indexAt(change.position.x)
                            change.consume()
                            change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                        }
                        pointed = null
                    }
                },
        ) {
            val values = history.filterNotNull()
            val scale = maxOf(GRAPH_MIN_SCALE_MS, (values.maxOrNull() ?: 0) * 1.2f)
            val step = if (last > 0) size.width / last else 0f
            val stroke = 1.5.dp.toPx()

            // A line drawn at the very top would be cut in half.
            fun y(value: Int) = stroke + (1 - value / scale) * (size.height - 2 * stroke)
            val line = Path()
            val area = Path()
            var runStart = -1
            history.forEachIndexed { index, value ->
                val x = index * step
                if (value != null) {
                    if (runStart < 0) {
                        line.moveTo(x, y(value))
                        area.moveTo(x, size.height)
                        area.lineTo(x, y(value))
                        runStart = index
                    } else {
                        line.lineTo(x, y(value))
                        area.lineTo(x, y(value))
                    }
                }
                if (runStart >= 0 && (value == null || index == last)) {
                    area.lineTo(if (value == null) (index - 1) * step else x, size.height)
                    area.close()
                    runStart = -1
                }
            }
            drawLine(floor, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), strokeWidth = 1.dp.toPx())
            drawPath(area, accent.copy(alpha = 0.14f))
            drawPath(line, accent, style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
            pointed?.let { index ->
                val x = index * step
                drawLine(crosshair, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
            }
        }
        val pointedIndex = pointed
        val pointedValue = pointedIndex?.let { history.getOrNull(it) }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 2.dp)) {
            val axisStyle = ElementCallTheme.typography.bodyXsRegular.merge(TabularNumbers)
            Text(
                text = stringResource(R.string.element_call_connection_seconds_ago, if (pointedValue != null) last - pointedIndex else last),
                style = axisStyle,
                color = ElementCallTheme.colors.textSecondary,
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = pointedValue?.let { stringResource(R.string.element_call_connection_ms, it) }
                    ?: stringResource(R.string.element_call_connection_now),
                style = axisStyle,
                color = ElementCallTheme.colors.textSecondary,
            )
        }
    }
}

@Composable
private fun ConnectionRows(stats: ElementCallConnectionStats, modifier: Modifier = Modifier) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = modifier) {
        stats.lossInPercent?.let { loss ->
            val percent = stringResource(R.string.element_call_connection_percent, String.format(Locale.getDefault(), "%.1f", loss))
            val description = stringResource(R.string.element_call_connection_received, percent)
            ConnectionRow(
                label = stringResource(R.string.element_call_connection_packet_loss),
                value = "↓ $percent",
                valueDescription = description,
            )
        }
        stats.jitterMs?.let {
            ConnectionRow(label = stringResource(R.string.element_call_connection_jitter), value = stringResource(R.string.element_call_connection_ms, it))
        }
        stats.server?.let { ConnectionRow(label = stringResource(R.string.element_call_connection_server), value = it) }
        stats.isEndToEndEncrypted?.let { isEncrypted ->
            ConnectionRow(
                label = stringResource(R.string.element_call_connection_encryption),
                value = stringResource(
                    if (isEncrypted) R.string.element_call_connection_encryption_on else R.string.element_call_connection_encryption_waiting
                ),
            )
        }
        // The codec is one for the camera and the screen, so it has a line of its own, and theirs fit on a phone.
        val codec = stats.videoCodec?.takeIf { stats.camera != null || stats.screenShare != null }
        codec?.let { ConnectionRow(label = stringResource(R.string.element_call_connection_video_codec), value = it.name) }
        stats.camera?.let { VideoSendRow(label = stringResource(R.string.element_call_connection_camera), send = it) }
        stats.screenShare?.let { VideoSendRow(label = stringResource(R.string.element_call_connection_screen_share), send = it) }
        // Lattice: what the server's budget holds them to, a line each under the figures, as on the desktop.
        stats.screenShareServerLimitBps?.let {
            ServerLimitLine(stringResource(R.string.element_call_connection_screen_share_server_limit, serverLimitMbps(it)))
        }
        stats.cameraServerLimitBps?.let {
            ServerLimitLine(stringResource(R.string.element_call_connection_camera_server_limit, serverLimitMbps(it)))
        }
    }
}

@Composable
private fun ServerLimitLine(text: String) {
    Text(
        text = text,
        style = ElementCallTheme.typography.bodySmRegular,
        color = ElementCallTheme.colors.textSecondary,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Lattice: a bitrate the server's budget holds a picture to, in Mbit/s: one decimal from 1 on, two below ("2.5", "0.67"). */
internal fun serverLimitMbps(bitsPerSecond: Long, locale: Locale = Locale.getDefault()): String {
    val mbps = bitsPerSecond / 1_000_000.0
    return DecimalFormat(if (mbps < 1) "0.##" else "0.#", DecimalFormatSymbols.getInstance(locale))
        .apply { roundingMode = RoundingMode.HALF_UP }
        .format(mbps)
}

@Composable
private fun VideoSendRow(label: String, send: ElementCallVideoSend) {
    val parts = listOfNotNull(
        "${send.width}×${send.height}",
        stringResource(R.string.element_call_connection_fps, send.framesPerSecond),
        send.bitsPerSecond?.let { bitrate(it) },
    )
    val note = when (send.limitation) {
        MatrixRtcQualityLimitation.BANDWIDTH -> stringResource(R.string.element_call_connection_limited_bandwidth)
        MatrixRtcQualityLimitation.CPU -> stringResource(R.string.element_call_connection_limited_cpu)
        MatrixRtcQualityLimitation.NONE, MatrixRtcQualityLimitation.OTHER -> null
    }
    ConnectionRow(label = label, value = parts.joinToString(" · "), note = note)
}

@Composable
private fun bitrate(bitsPerSecond: Long): String = if (bitsPerSecond >= 1_000_000) {
    stringResource(R.string.element_call_connection_mbps, String.format(Locale.getDefault(), "%.1f", bitsPerSecond / 1_000_000.0))
} else {
    stringResource(R.string.element_call_connection_kbps, (bitsPerSecond / 1000.0).roundToInt())
}

@Composable
private fun ConnectionRow(label: String, value: String, valueDescription: String? = null, note: String? = null) {
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(
            text = label,
            style = ElementCallTheme.typography.bodyMdRegular,
            color = ElementCallTheme.colors.textSecondary,
            maxLines = 1,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.weight(1f)) {
            Text(
                text = value,
                style = ElementCallTheme.typography.bodyMdRegular.merge(TabularNumbers),
                color = ElementCallTheme.colors.textPrimary,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = if (valueDescription != null) Modifier.clearAndSetSemantics { contentDescription = valueDescription } else Modifier,
            )
            note?.let {
                Text(
                    text = it,
                    style = ElementCallTheme.typography.bodyXsRegular,
                    color = ElementCallTheme.colors.textSecondary,
                    textAlign = TextAlign.End,
                )
            }
        }
    }
}

/** A minute of pings around [base] ms, made up, with a spike and, if [gapAt] is given, a few seconds with no answer. */
internal fun aPingHistory(base: Int = 30, spikeAt: Int = 18, gapAt: Int? = null, seconds: Int = 60): ImmutableList<Int?> =
    List(seconds) { index ->
        when {
            gapAt != null && index in gapAt until gapAt + 4 -> null
            index == spikeAt -> base * 3
            index == spikeAt + 1 -> base * 2
            else -> base + (sin(index / 4.0) * base * 0.12).roundToInt()
        }
    }.toImmutableList()

internal fun aConnectionStats(
    quality: ElementCallConnectionQuality = ElementCallConnectionQuality.GOOD,
    pingMs: Int? = 30,
    history: ImmutableList<Int?> = aPingHistory(),
    lossInPercent: Float? = 0.2f,
    jitterMs: Int? = 4,
    isEndToEndEncrypted: Boolean? = true,
    camera: ElementCallVideoSend? = null,
    screenShare: ElementCallVideoSend? = null,
    cameraServerLimitBps: Long? = null,
    screenShareServerLimitBps: Long? = null,
) = ElementCallConnectionStats(
    quality = quality,
    pingMs = pingMs,
    averagePingMs = history.filterNotNull().takeIf { it.isNotEmpty() }?.average()?.roundToInt(),
    pingHistory = history,
    lossInPercent = lossInPercent,
    jitterMs = jitterMs,
    server = "livekit-jwt.call.example.org",
    isEndToEndEncrypted = isEndToEndEncrypted,
    videoCodec = MatrixRtcVideoCodec.VP8,
    camera = camera,
    screenShare = screenShare,
    cameraServerLimitBps = cameraServerLimitBps,
    screenShareServerLimitBps = screenShareServerLimitBps,
)

/** What the card shows: the bars' level and what was measured. */
internal data class CallConnectionCard(val level: CallSignalLevel, val stats: ElementCallConnectionStats?)

internal class CallConnectionCardPreviewParam : PreviewParameterProvider<CallConnectionCard> {
    override val values = sequenceOf(
        CallConnectionCard(
            level = CallSignalLevel.GOOD,
            stats = aConnectionStats(
                camera = aVideoSend(width = 1280, height = 720, framesPerSecond = 30, bitsPerSecond = 1_240_000),
                screenShare = aVideoSend(width = 1920, height = 1080, framesPerSecond = 15, bitsPerSecond = 2_400_000),
            ),
        ),
        CallConnectionCard(
            level = CallSignalLevel.FAIR,
            stats = aConnectionStats(
                quality = ElementCallConnectionQuality.FAIR,
                pingMs = 164,
                history = aPingHistory(base = 150, gapAt = 40),
                lossInPercent = 3.4f,
                jitterMs = 21,
                camera = aVideoSend(
                    width = 640,
                    height = 360,
                    framesPerSecond = 24,
                    bitsPerSecond = 420_000,
                    limitation = MatrixRtcQualityLimitation.BANDWIDTH,
                ),
            ),
        ),
        CallConnectionCard(
            level = CallSignalLevel.POOR,
            stats = aConnectionStats(
                quality = ElementCallConnectionQuality.POOR,
                pingMs = null,
                history = aPingHistory(base = 280, gapAt = 52).mapIndexed { index, value -> value.takeIf { index > 20 } }.toImmutableList(),
                lossInPercent = 9.1f,
                jitterMs = 48,
                isEndToEndEncrypted = false,
            ),
        ),
        CallConnectionCard(level = CallSignalLevel.GOOD, stats = null),
        // Lattice: a server whose budget, 20 Mbit/s, is shared by eight viewers: 2.5 Mbit/s for each.
        CallConnectionCard(
            level = CallSignalLevel.GOOD,
            stats = aConnectionStats(
                camera = aVideoSend(width = 1280, height = 720, framesPerSecond = 30, bitsPerSecond = 2_380_000),
                screenShare = aVideoSend(width = 1920, height = 1080, framesPerSecond = 30, bitsPerSecond = 2_410_000),
                cameraServerLimitBps = 2_500_000,
                screenShareServerLimitBps = 2_500_000,
            ),
        ),
    )
}

private fun aVideoSend(
    width: Int,
    height: Int,
    framesPerSecond: Int,
    bitsPerSecond: Long,
    limitation: MatrixRtcQualityLimitation = MatrixRtcQualityLimitation.NONE,
) = ElementCallVideoSend(width = width, height = height, framesPerSecond = framesPerSecond, bitsPerSecond = bitsPerSecond, limitation = limitation)

// The sheet itself needs a real window, so what it holds is previewed.
@PreviewsDayNight
@Composable
internal fun ElementCallConnectionCardPreview(@PreviewParameter(CallConnectionCardPreviewParam::class) card: CallConnectionCard) = ElementCallPreview {
    Box(modifier = Modifier.background(ElementCallTheme.colors.bgSubtlePrimary).padding(vertical = 16.dp)) {
        ElementCallConnectionCard(level = card.level, stats = card.stats)
    }
}

@PreviewsDayNight
@Composable
internal fun CallSignalBarsButtonPreview() = ElementCallPreview {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.background(ElementCallTheme.colors.bgCanvas).padding(16.dp),
    ) {
        CallSignalLevel.entries.forEach { level ->
            CallSignalBarsButton(level = level, isJudged = true, onClick = {})
        }
    }
}
