// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.aliothlab.batterymonitor.R
import io.github.aliothlab.batterymonitor.core.Part
import io.github.aliothlab.batterymonitor.core.Peak
import io.github.aliothlab.batterymonitor.core.Period
import io.github.aliothlab.batterymonitor.core.Range
import io.github.aliothlab.batterymonitor.core.Summary
import io.github.aliothlab.batterymonitor.core.peaks
import io.github.aliothlab.batterymonitor.core.summary
import io.github.aliothlab.batterymonitor.data.AppList
import io.github.aliothlab.batterymonitor.data.Records
import io.github.aliothlab.batterymonitor.data.Store
import kotlinx.coroutines.launch

@Composable
fun HistoryPage(store: Store, open: (Page) -> Unit, retry: () -> Unit) {
	var range by rememberSaveable { mutableStateOf(Range.DAY) }
	/** Start and end of the selected period. */
	var selection by rememberSaveable { mutableStateOf<Pair<Long, Long>?>(null) }
	var expanded by rememberSaveable { mutableStateOf(false) }
	val records = store.records
	val shown = remember(records, range) { records?.history?.period?.let(range::of) }
	val selected = selection?.let { Period(it.first, it.second) }?.takeIf { shown != null && it.overlap(shown) > 0 }
	fun select(period: Period?) {
		selection = period?.run { start to end }
	}
	BackHandler(selected != null) { select(null) }

	val peaks = remember(records, shown) { if (shown == null) emptyList() else records!!.history.peaks(shown, 3) }
	val summary = remember(records, shown, selected) { shown?.let { records!!.estimate.summary(selected ?: it) } }
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	var unnamed by remember { mutableStateOf(AppList.denied(context)) }
	val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
		unnamed = AppList.denied(context)
		if (!unnamed) scope.launch { store.load() }
	}
	val list = rememberLazyListState()
	LaunchedEffect(selected) { if (selected != null) list.reveal(if (peaks.isEmpty()) 3 else 4) }
	TabPage(R.string.history, open, list) {
		records(store, retry) { all ->
			if (shown == null) return@records item(key = "empty") { Message(stringResource(R.string.empty)) }
			item(key = "ranges") {
				Ranges(range) {
					range = it
					select(null)
				}
			}
			if (peaks.isNotEmpty()) item(key = "peaks") { Peaks(peaks, selected, all, ::select) }
			item(key = "timeline") {
				Column {
					Gap()
					Card(0, 1) { Timeline(all.history, range, shown, selected, ::select) }
				}
			}
			if (summary != null) details(selected ?: shown, range.takeIf { selected == null }, summary, all, expanded, { expanded = true }, { select(null) }, open)
			if (unnamed) item(key = "names") {
				Column {
					Gap()
					Row(0, 1, stringResource(R.string.names), summary = stringResource(R.string.names_body), icon = { ListIcon(R.drawable.settings) }, onClick = { request.launch(AppList.PERMISSION) })
				}
			}
		}
	}
}

/** Scrolls so that the item at [index] starts in the middle of the screen, unless it is already visible. */
private suspend fun LazyListState.reveal(index: Int) {
	val item = layoutInfo.visibleItemsInfo.find { it.index == index }
	if (item == null || item.offset + item.size > layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding) animateScrollToItem(index, -layoutInfo.viewportSize.height / 2)
}

@Composable
private fun Ranges(selected: Range, select: (Range) -> Unit) = Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
	val measurer = rememberTextMeasurer()
	val style = MaterialTheme.typography.labelLargeEmphasized
	val density = LocalDensity.current
	for (range in Range.entries) ToggleButton(
		range == selected, { select(range) },
		// Large text only fits if the longer labels get more space.
		Modifier.weight(if (density.fontScale > LARGE) measurer.measure(stringResource(range.label), style).size.width + with(density) { RANGE_PADDING.toPx() * 2 } else 1f).fillMaxHeight().semantics { role = Role.RadioButton },
		shapes = when (range) {
			Range.entries.first() -> ButtonGroupDefaults.connectedLeadingButtonShapes()
			Range.entries.last() -> ButtonGroupDefaults.connectedTrailingButtonShapes()
			else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
		},
		colors = ToggleButtonDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
		contentPadding = PaddingValues(RANGE_PADDING, 10.dp),
	) { Text(stringResource(range.label), textAlign = TextAlign.Center) }
}

private val RANGE_PADDING = 8.dp

private val Range.label
	get() = when (this) {
		Range.DAY -> R.string.range_day
		Range.DAYS -> R.string.range_days
		Range.ALL -> R.string.range_all
	}

/** Number of apps to display for each of the hottest periods. */
private const val CAUSES = 3

/** The hottest periods, each with what used the most energy. */
@Composable
private fun Peaks(peaks: List<Peak>, selected: Period?, records: Records, select: (Period?) -> Unit) = Column {
	GroupLabel(stringResource(R.string.peaks))
	val context = LocalContext.current
	Row(Modifier.bleed(MARGIN).horizontalScroll(rememberScrollState()).padding(horizontal = MARGIN).height(IntrinsicSize.Max), Arrangement.spacedBy(8.dp)) {
		for (peak in peaks) {
			val summary = remember(records, peak) { records.estimate.summary(peak.period) } ?: continue
			val active = peak.period == selected
			val colors = MaterialTheme.colorScheme
			Surface(
				{ select(peak.period.takeIf { !active }) }, Modifier.fillMaxHeight().semantics { this.selected = active }, shape = MaterialTheme.shapes.large,
				color = if (active) colors.secondaryContainer else colors.surfaceBright,
			) {
				Column(Modifier.widthIn(max = 280.dp).padding(16.dp, 12.dp)) {
					Text(context.degrees(peak.temperature), style = MaterialTheme.typography.titleLargeEmphasized)
					Text(context.dayAndTimes(peak.period), color = if (active) colors.onSecondaryContainer else colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
					Spacer(Modifier.height(8.dp))
					val charged = summary.charged?.takeIf { summary.charging * 2 > peak.period.duration }
					val power = if (charged != null) stringResource(R.string.charging_at, context.watts(charged)) else summary.used?.let { stringResource(R.string.used_at, context.watts(it)) }
					if (power != null) Text(power, style = MaterialTheme.typography.bodyMedium)
					for (app in summary.apps.take(CAUSES)) Text("${records.app(app.uid).label} ${context.share(app.share)}", style = MaterialTheme.typography.bodyMedium)
				}
			}
		}
	}
}

/** What happened in [period]. [range] is null if the period was selected in the timeline. */
private fun LazyListScope.details(
	period: Period, range: Range?, summary: Summary, records: Records, all: Boolean, showAll: () -> Unit, clear: () -> Unit, open: (Page) -> Unit,
) {
	item(key = "details") {
		val context = LocalContext.current
		Column {
			Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(start = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
				Text(
					range?.let { stringResource(it.title) } ?: context.dayAndTimes(period), Modifier.weight(1f).semantics { heading() },
					style = MaterialTheme.typography.titleLargeEmphasized,
				)
				if (range == null) IconButton(clear) { Icon(painterResource(R.drawable.close), stringResource(R.string.clear)) }
			}
			Card(0, 1) {
				Facts(
					listOfNotNull(
						Fact(stringResource(R.string.hottest), context.degrees(summary.hottest)),
						Fact(stringResource(R.string.level), stringResource(R.string.from_to, context.percent(summary.levels.first.toDouble()), context.percent(summary.levels.second.toDouble()))),
						summary.charged?.let { Fact(stringResource(R.string.charging_power), context.watts(it), context.duration(summary.charging)) },
						summary.used?.let { used -> Fact(stringResource(R.string.used_power), context.watts(used), records.estimate.usual?.let { stringResource(R.string.usual, context.watts(it)) }) },
					),
				)
			}
		}
	}
	val apps = if (all) summary.apps else summary.apps.take(TOP)
	val rest = summary.apps.size - apps.size
	val standby = summary.standby.takeIf { it >= .05 }
	val count = apps.size + (if (rest > 0) 1 else 0) + if (standby != null) 1 else 0
	if (count > 0) item(key = "apps") { GroupLabel(stringResource(R.string.apps)) }
	items(apps.size, { "app ${apps[it].uid}" }) { i ->
		val app = apps[i]
		val context = LocalContext.current
		val info = records.app(app.uid)
		Row(
			i, count, info.label, context.share(app.share), if (app.foreground >= HALF_MINUTE) stringResource(R.string.screen_time_of, context.duration(app.foreground)) else null,
			{ AppIcon(info) }, { open(Page.App(app.uid, period.start, period.end)) },
		)
	}
	if (rest > 0) item(key = "more") {
		val context = LocalContext.current
		Row(apps.size, count, pluralStringResource(R.plurals.more_apps, rest, rest), context.share(summary.apps.drop(apps.size).sumOf { it.share }), icon = { ListIcon(R.drawable.more_horiz) }, onClick = showAll)
	}
	if (standby != null) item(key = "standby") {
		Row(count - 1, count, stringResource(R.string.standby), LocalContext.current.share(standby), icon = { ListIcon(R.drawable.standby) })
	}
	val parts = summary.parts.filterValues { it >= HALF_MINUTE }.toList()
	if (parts.isNotEmpty()) item(key = "device") { GroupLabel(stringResource(R.string.device)) }
	items(parts.size, { "part ${parts[it].first}" }) { i ->
		val (part, time) = parts[i]
		Row(i, parts.size, stringResource(part.label), LocalContext.current.duration(time))
	}
}

private const val TOP = 6

/** Shorter times would be displayed as 0 minutes. */
private const val HALF_MINUTE = 30_000L

private val Range.title
	get() = when (this) {
		Range.DAY -> R.string.last_day
		Range.DAYS -> R.string.last_days
		Range.ALL -> R.string.all_records
	}

private val Part.label
	get() = when (this) {
		Part.SCREEN -> R.string.screen_time
		Part.AWAKE -> R.string.awake
		Part.CALL -> R.string.call
		Part.CAMERA -> R.string.camera
		Part.VIDEO -> R.string.video
		Part.AUDIO -> R.string.audio
		Part.GPS -> R.string.gps
		Part.FLASHLIGHT -> R.string.flashlight
		Part.WEAK_SIGNAL -> R.string.weak_signal
	}
