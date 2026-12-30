// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.github.aliothlab.batterymonitor.R
import io.github.aliothlab.batterymonitor.core.History
import io.github.aliothlab.batterymonitor.core.Period
import io.github.aliothlab.batterymonitor.core.Point
import io.github.aliothlab.batterymonitor.core.Range
import io.github.aliothlab.batterymonitor.core.lines
import io.github.aliothlab.batterymonitor.core.plugged
import io.github.aliothlab.batterymonitor.core.slots
import io.github.aliothlab.batterymonitor.core.temperatureRange
import io.github.aliothlab.batterymonitor.core.times
import java.time.Duration
import java.time.ZoneId

/** Colors of the two lines: orange and blue, with the same contrast in both themes. */
val temperatureColor @Composable get() = if (isSystemInDarkTheme()) Color(0xffe76624) else Color(0xfff47230)
val levelColor @Composable get() = if (isSystemInDarkTheme()) Color(0xff338ced) else Color(0xff257de0)

/**
 * The battery temperature and level in [period], one above the other. A tap selects a part of the time, and a drag
 * several. [selected] is highlighted.
 */
@Composable
fun Timeline(history: History, range: Range, period: Period, selected: Period?, onSelect: (Period?) -> Unit) {
	val context = LocalContext.current
	val density = LocalDensity.current
	val haptic = LocalHapticFeedback.current
	val zone = ZoneId.systemDefault()
	val measurer = rememberTextMeasurer()
	val style = MaterialTheme.typography.labelSmall
	var width by remember { mutableIntStateOf(0) }

	val temperature = remember(history, period, width) { Curve(if (width == 0) emptyList() else history.lines(period, width, Point::temperature), ::temperatureRange) }
	val level = remember(history, period, width) { Curve(if (width == 0) emptyList() else history.lines(period, width, Point::level)) { 0..100 } }
	val degrees = remember(temperature, style) { temperature.marks.map { it to measurer.measure("${it / 10}°", style) } }
	val percent = remember(level, style) { level.marks.map { it to measurer.measure(context.percent(it.toDouble()), style) } }
	val highest = remember(temperature, style) { measurer.measure(context.degrees(temperature.highest), style.copy(fontWeight = FontWeight.Bold)) }
	val margin = (degrees + percent).maxOf { it.second.size.width } + with(density) { 8.dp.roundToPx() }
	val plot = (width - margin).coerceAtLeast(1).toFloat()
	val ticks = remember(period, range, style, plot) {
		val all = times(period, range.mark, zone).map { it to measurer.measure(if (range.mark < Duration.ofDays(1)) context.time(it) else context.shortDate(it), style) }
		// Leaves out some if there is not enough space for all.
		val fit = (plot / (1.4f * (all.maxOfOrNull { it.second.size.width } ?: 1))).toInt().coerceAtLeast(1)
		all.filterIndexed { i, _ -> i % ((all.size + fit - 1) / fit).coerceAtLeast(1) == 0 }
	}
	val slots = remember(period, range) { slots(period, range.slot, zone) }
	val plugged = remember(history, period) { history.plugged(period) }

	val current by rememberUpdatedState(selected)
	val select by rememberUpdatedState(onSelect)
	fun slot(x: Float) = (period.start + period.duration * (x / plot).coerceIn(0f, 1f)).toLong().let { at -> slots.last { it.start <= at } }

	/** Selects the slot before or after the current selection. */
	fun move(step: Int): Boolean {
		val from = current?.let { now -> slots.indexOfFirst { it.end > now.start } } ?: if (step > 0) -1 else slots.size
		select(slots.getOrNull(from + step) ?: return false)
		return true
	}

	val previous = stringResource(R.string.a11y_previous)
	val next = stringResource(R.string.a11y_next)
	val description = stringResource(
		R.string.a11y_timeline, context.degrees(temperature.lowest), context.degrees(temperature.highest), context.percent(level.lowest.toDouble()), context.percent(level.highest.toDouble()),
	)
	val state = selected?.let { context.dayAndTimes(it) }
	Column(
		Modifier.fillMaxWidth().onSizeChanged { width = it.width }
			.semantics {
				contentDescription = description
				if (state != null) stateDescription = state
				customActions = listOf(CustomAccessibilityAction(previous) { move(-1) }, CustomAccessibilityAction(next) { move(1) })
			}
			.pointerInput(period, slots, plot) {
				detectTapGestures { at ->
					val slot = slot(at.x)
					haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
					select(slot.takeIf { current?.let { now -> now.overlap(slot) > 0 } != true })
				}
			}
			.pointerInput(period, slots, plot) {
				var from = slots.first()
				var last = from
				detectHorizontalDragGestures(onDragStart = {
					from = slot(it.x)
					last = from
					haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
					select(from)
				}) { change, _ ->
					val to = slot(change.position.x)
					if (to != last) {
						last = to
						haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
						select(Period(minOf(from.start, to.start), maxOf(from.end, to.end)))
					}
				}
			},
	) {
		Legend(stringResource(R.string.battery_temperature), temperatureColor)
		Plot(temperature, degrees, period, plot, temperatureColor, selected, highest)
		Spacer(Modifier.height(16.dp))
		FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
			Legend(stringResource(R.string.level), levelColor)
			if (plugged.isNotEmpty()) Legend(stringResource(R.string.legend_charging), MaterialTheme.colorScheme.tertiary)
		}
		Plot(level, percent, period, plot, levelColor, selected, plugged = plugged, ticks = ticks)
	}
}

/** The name of a curve or bar and its color. */
@Composable
private fun Legend(name: String, color: Color) = Row(Modifier.padding(bottom = 6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
	Box(Modifier.size(10.dp, 4.dp).background(color, CircleShape))
	Text(name, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
}

/** Lines and the [range] of values to display. */
private class Curve(val lines: List<List<Pair<Long, Int>>>, range: (Iterable<Int>) -> IntRange) {
	private val values = lines.flatten().map { it.second }
	val lowest = values.minOrNull() ?: 0

	/** The first point with the highest value. */
	val top = lines.flatten().maxByOrNull { it.second }
	val highest = values.maxOrNull() ?: 0
	val range = range(values)
	val marks = listOf(this.range.last, (this.range.first + this.range.last) / 2, this.range.first)
}

/** Height of a curve. */
private val PLOT = 104.dp

/** Distance between the highest point and its label. */
private val LABEL_GAP = 7.dp

/** One curve. [highest] is the label of the highest value. [plugged] is displayed as a bar below it, followed by the [ticks] of the time axis. */
@Composable
private fun Plot(
	curve: Curve,
	marks: List<Pair<Int, TextLayoutResult>>,
	period: Period,
	plot: Float,
	color: Color,
	selected: Period?,
	highest: TextLayoutResult? = null,
	plugged: List<Period>? = null,
	ticks: List<Pair<Long, TextLayoutResult>> = emptyList(),
) {
	val ink = MaterialTheme.colorScheme.onSurfaceVariant
	val text = MaterialTheme.colorScheme.onSurface
	val surface = MaterialTheme.colorScheme.surfaceBright
	val grid = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f)
	val charging = MaterialTheme.colorScheme.tertiary
	val spec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
	/** The unselected parts are dimmed. */
	val dim by animateFloatAsState(if (selected == null) 1f else .3f, MaterialTheme.motionScheme.fastEffectsSpec())
	fun fraction(time: Long) = ((time - period.start).toFloat() / period.duration).coerceIn(0f, 1f)
	// Remains in place while it fades out.
	var last by remember(period) { mutableStateOf(selected) }
	if (selected != null) last = selected
	val from by animateFloatAsState(last?.let { fraction(it.start) } ?: 0f, spec)
	val to by animateFloatAsState(last?.let { fraction(it.end) } ?: 1f, spec)
	val band = MaterialTheme.colorScheme.secondaryContainer
	val label = marks.first().second.size.height
	val bar = with(LocalDensity.current) { 4.dp.toPx() }
	/** Space for the label of the highest value. */
	val above = if (highest == null) 0f else highest.size.height + with(LocalDensity.current) { LABEL_GAP.toPx() }
	val below = with(LocalDensity.current) { (if (plugged == null) 0f else 2.5f * bar) + if (ticks.isEmpty()) 0f else label + 6.dp.toPx() }

	Spacer(
		Modifier.fillMaxWidth().height(PLOT + with(LocalDensity.current) { (above + below).toDp() }).drawWithCache {
			val top = maxOf(above, label / 2f)
			val bottom = size.height - below - if (plugged == null) label / 2f else 0f
			fun x(time: Long) = (time - period.start).toFloat() / period.duration * plot
			fun y(value: Int) = bottom - (value - curve.range.first).toFloat() / (curve.range.last - curve.range.first) * (bottom - top)
			val strokes = curve.lines.map { line ->
				Path().apply { line.forEachIndexed { i, (time, value) -> if (i == 0) moveTo(x(time), y(value)) else lineTo(x(time), y(value)) } }
			}
			val areas = curve.lines.mapIndexed { i, line ->
				Path().apply {
					addPath(strokes[i])
					lineTo(x(line.last().first), bottom)
					lineTo(x(line.first().first), bottom)
					close()
				}
			}
			val fill = Brush.verticalGradient(listOf(color.copy(alpha = .28f), color.copy(alpha = .02f)), top, bottom)
			val stroke = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
			val radius = CornerRadius(8.dp.toPx())
			onDrawBehind {
				if (dim < 1f) drawRoundRect(band, Offset(from * plot, 0f), Size((to - from) * plot, size.height - if (ticks.isEmpty()) 0f else label + 3.dp.toPx()), radius, alpha = (1 - dim) / .7f)
				for ((mark, label) in marks) {
					drawLine(grid, Offset(0f, y(mark)), Offset(plot, y(mark)), 1.dp.toPx())
					drawText(label, ink, Offset(size.width - label.size.width, y(mark) - label.size.height / 2f))
				}
				fun curves(alpha: Float) {
					areas.forEach { drawPath(it, fill, alpha) }
					strokes.forEach { drawPath(it, color, alpha, stroke) }
				}
				clipRect(0f, 0f, plot, size.height) { curves(dim) }
				if (dim < 1f) clipRect(from * plot, 0f, to * plot, size.height) { curves(1f) }
				if (highest != null && curve.top != null) {
					val at = Offset(x(curve.top.first), y(curve.top.second))
					drawCircle(surface, 5.dp.toPx(), at)
					drawCircle(color, 3.5.dp.toPx(), at)
					val left = (at.x - highest.size.width / 2f).coerceIn(0f, (plot - highest.size.width).coerceAtLeast(0f))
					drawText(highest, text, Offset(left, at.y - above))
				}
				for (span in plugged.orEmpty()) {
					val start = x(maxOf(span.start, period.start))
					drawRoundRect(charging, Offset(start, bottom + 1.5f * bar), Size((x(minOf(span.end, period.end)) - start).coerceAtLeast(bar), bar), CornerRadius(bar / 2))
				}
				for ((time, text) in ticks) {
					val left = (x(time) - text.size.width / 2f).coerceIn(0f, (plot - text.size.width).coerceAtLeast(0f))
					drawText(text, ink, Offset(left, size.height - label))
				}
			}
		},
	)
}
