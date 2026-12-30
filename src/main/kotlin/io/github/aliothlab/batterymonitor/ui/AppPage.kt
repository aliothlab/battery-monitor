// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.Formatter
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.github.aliothlab.batterymonitor.R
import io.github.aliothlab.batterymonitor.core.MINUTE
import io.github.aliothlab.batterymonitor.core.Period
import io.github.aliothlab.batterymonitor.core.cpu
import io.github.aliothlab.batterymonitor.data.Records
import io.github.aliothlab.batterymonitor.data.isOwn

/** What an app has used in [period]. */
@Composable
fun AppPage(records: Records, uid: Int, period: Period, onBack: () -> Unit) {
	val context = LocalContext.current
	val app = records.app(uid)
	val use = remember(records, uid, period) { records.estimate.energy(period).apps[uid] }
	val cpu = remember(records, uid, period) { records.history.cpu(uid, period, (period.duration / (15 * MINUTE)).toInt().coerceAtMost(BARS)) }
	val processes = records.processes(uid)
	ListPage(app.label, context.dayAndTimes(period), onBack, { AppIcon(app, 48.dp) }) {
		if (use != null) {
			item(key = "facts") {
				Card(0, 1) {
					Facts(
						listOfNotNull(
							Fact(stringResource(R.string.energy), context.share(use.share)),
							if (use.foreground >= SECOND) Fact(stringResource(R.string.screen_time), context.duration(use.foreground)) else null,
							if (use.cpu >= SECOND) Fact(stringResource(R.string.cpu_time), context.duration(use.cpu)) else null,
							if (use.data >= KILOBYTE) Fact(stringResource(R.string.data), Formatter.formatShortFileSize(context, use.data)) else null,
						),
					)
				}
			}
			if (use.cpu >= SECOND && cpu.size >= FEW) item(key = "cpu") {
				Column {
					GroupLabel(stringResource(R.string.cpu_time))
					Card(0, 1) { Bars(cpu, period) }
				}
			}
		}
		val start = records.statistics.start
		if (processes.size > 1 && start != null) item(key = "processes") {
			Column {
				GroupLabel(stringResource(R.string.processes))
				Text(
					stringResource(R.string.processes_since, context.dayAndTime(start)), Modifier.padding(16.dp, 0.dp, 16.dp, 10.dp),
					MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
				)
			}
		}
		if (processes.size > 1 && start != null) items(processes.size, { "process ${processes[it].name}" }) {
			val process = processes[it]
			Row(it, processes.size, process.label ?: process.name, context.share(process.share), process.name.takeIf { process.label != null })
		}
		if (app.packageName != null && !app.removed && isOwn(uid)) item(key = "settings") {
			Column {
				Gap()
				Row(0, 1, stringResource(R.string.app_info), icon = { ListIcon(R.drawable.settings) }, onClick = {
					context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", app.packageName, null)))
				})
			}
		}
	}
}

/** Highest number of bars. */
private const val BARS = 36

/** Fewer bars say little about the course. */
private const val FEW = 4

/** Less is not worth mentioning. */
private const val SECOND = 1_000L
private const val KILOBYTE = 1_000L

/** The CPU time in equal parts of [period]. */
@Composable
private fun Bars(values: List<Long>, period: Period) {
	val context = LocalContext.current
	val measurer = rememberTextMeasurer()
	val style = MaterialTheme.typography.labelSmall
	val ink = MaterialTheme.colorScheme.onSurfaceVariant
	val grid = MaterialTheme.colorScheme.outlineVariant
	val color = MaterialTheme.colorScheme.primary
	val highest = values.max()
	val top = measurer.measure(context.duration(highest), style)
	val start = measurer.measure(context.axis(period.start, period), style)
	val end = measurer.measure(context.axis(period.end, period), style)
	val growth = remember { Animatable(0f) }
	val spec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()
	LaunchedEffect(Unit) { growth.animateTo(1f, spec) }
	val description = stringResource(R.string.a11y_cpu, context.duration(highest))
	val label = with(LocalDensity.current) { top.size.height.toDp() }
	Spacer(
		Modifier.fillMaxWidth().height(96.dp + label * 2).semantics { contentDescription = description }.drawWithCache {
			val high = top.size.height + 4.dp.toPx()
			val low = size.height - start.size.height - 6.dp.toPx()
			val step = size.width / values.size
			val width = step - 2.dp.toPx()
			onDrawBehind {
				drawText(top, ink)
				drawLine(grid, Offset(0f, high), Offset(size.width, high), 1.dp.toPx())
				drawLine(grid, Offset(0f, low), Offset(size.width, low), 1.dp.toPx())
				values.forEachIndexed { i, value ->
					if (value == 0L) return@forEachIndexed
					val height = ((low - high) * value / highest * growth.value).coerceAtLeast(2.dp.toPx())
					drawRoundRect(color, Offset(i * step + 1.dp.toPx(), low - height), Size(width, height), CornerRadius(minOf(width / 2, 4.dp.toPx())))
				}
				drawText(start, ink, Offset(0f, size.height - start.size.height))
				drawText(end, ink, Offset(size.width - end.size.width, size.height - end.size.height))
			}
		},
	)
}
