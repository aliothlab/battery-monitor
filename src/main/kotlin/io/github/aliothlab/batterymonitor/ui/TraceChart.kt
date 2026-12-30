// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.github.aliothlab.batterymonitor.R
import io.github.aliothlab.batterymonitor.core.Trace
import io.github.aliothlab.batterymonitor.core.axis
import io.github.aliothlab.batterymonitor.core.marks

/** Draws the lines of [trace] with their values from [low] to [high] in [area], which ends at the last value. */
private fun DrawScope.curve(trace: Trace, gap: Long, low: Float, high: Float, area: Rect, color: Color, fill: Boolean) {
	val end = trace.values.last().first
	fun x(time: Long) = area.right - (end - time).toFloat() / trace.length * area.width
	fun y(value: Float) = area.bottom - (value - low) / (high - low) * area.height
	for (line in trace.lines(gap)) {
		val path = Path()
		line.forEachIndexed { i, (time, value) -> if (i == 0) path.moveTo(x(time), y(value)) else path.lineTo(x(time), y(value)) }
		if (fill) drawPath(
			Path().apply {
				addPath(path)
				lineTo(x(line.last().first), y(0f))
				lineTo(x(line.first().first), y(0f))
				close()
			},
			Brush.verticalGradient(listOf(color.copy(alpha = .28f), color.copy(alpha = .02f)), area.top, area.bottom),
		)
		if (line.size > 1) drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
	}
	drawCircle(color, 3.dp.toPx(), Offset(area.right, y(trace.values.last().second)))
}

/** The power in [trace] in W. Its lines are interrupted where nothing was measured for longer than [gap]. */
@Composable
fun TraceChart(trace: Trace, gap: Long, color: Color, modifier: Modifier) {
	val context = LocalContext.current
	val measurer = rememberTextMeasurer()
	val style = MaterialTheme.typography.labelSmall
	val ink = MaterialTheme.colorScheme.onSurfaceVariant
	val grid = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .6f)
	val range = axis(trace.values.map { it.second })
	val marks = marks(range).map { it to measurer.measure(if (it == 0f) context.number(0.0, 0) else context.watts(it.toDouble()), style) }
	val start = measurer.measure(stringResource(R.string.ago, context.duration(trace.length)), style)
	val end = measurer.measure(stringResource(R.string.now_axis), style)
	val label = with(LocalDensity.current) { start.size.height.toDp() }
	val values = trace.values.map { it.second }
	val description = stringResource(R.string.a11y_power, context.watts(values.min().toDouble()), context.watts(values.max().toDouble()))
	Spacer(
		modifier.fillMaxWidth().height(112.dp + label * 2).semantics { contentDescription = description }.drawWithCache {
			val area = Rect(0f, start.size.height / 2f, size.width - marks.maxOf { it.second.size.width } - 8.dp.toPx(), size.height - start.size.height * 1.5f - 4.dp.toPx())
			onDrawBehind {
				for ((value, text) in marks) {
					val y = area.bottom - (value - range.start) / (range.endInclusive - range.start) * area.height
					drawLine(grid, Offset(0f, y), Offset(area.right, y), 1.dp.toPx())
					drawText(text, ink, Offset(size.width - text.size.width, y - text.size.height / 2f))
				}
				curve(trace, gap, range.start, range.endInclusive, area, color, true)
				drawText(start, ink, Offset(0f, size.height - start.size.height))
				drawText(end, ink, Offset(area.right - end.size.width, size.height - end.size.height))
			}
		},
	)
}

/** A small curve without an axis. Changes of less than [SMALL] fill only a part of its height. */
@Composable
fun Sparkline(trace: Trace, gap: Long, color: Color, modifier: Modifier) = Spacer(
	modifier.drawBehind {
		val values = trace.values.map { it.second }
		val middle = (values.min() + values.max()) / 2
		val half = maxOf(values.max() - values.min(), SMALL) / 2
		val space = 3.dp.toPx()
		curve(trace, gap, middle - half, middle + half, Rect(0f, space, size.width - space, size.height - space), color, false)
	},
)

private const val SMALL = 4f
