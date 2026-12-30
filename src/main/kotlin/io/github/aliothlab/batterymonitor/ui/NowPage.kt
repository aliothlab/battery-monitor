// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.ui

import android.os.BatteryManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.aliothlab.batterymonitor.R
import io.github.aliothlab.batterymonitor.core.Trace
import io.github.aliothlab.batterymonitor.data.AccessState
import io.github.aliothlab.batterymonitor.data.Battery
import io.github.aliothlab.batterymonitor.data.FAST
import io.github.aliothlab.batterymonitor.data.Live
import io.github.aliothlab.batterymonitor.data.SLOW
import io.github.aliothlab.batterymonitor.data.Store
import kotlin.math.abs

/** What the phone is doing now. */
@Composable
fun NowPage(live: Live, store: Store, open: (Page) -> Unit) = TabPage(R.string.now, open) {
	live.battery?.let { item(key = "power") { Power(it, live.power, live.input) } }
	if (store.access != AccessState.ALLOWED) item(key = "access") { Access(store) }
	item(key = "temperature") { GroupLabel(stringResource(R.string.temperature)) }
	heat(live)
	live.load?.let { total ->
		val apps = live.apps.filter { it.share >= .1 }.take(APPS)
		item(key = "cpu") { GroupLabel(stringResource(R.string.cpu_use)) }
		item(key = "total") { Row(0, apps.size + 1, stringResource(R.string.cpu_total), LocalContext.current.share(total)) }
		items(apps.size, { "load ${apps[it].owner}" }) {
			val (owner, share) = apps[it]
			Row(it + 1, apps.size + 1, owner.label, LocalContext.current.share(share), icon = { AppIcon(owner.packageName) })
		}
	}
}

/** Number of apps to display. */
private const val APPS = 8

/** The power of the battery now and in the last minutes. */
@Composable
private fun Power(battery: Battery, trace: Trace, input: Double?) = Card(0, 1) {
	val context = LocalContext.current
	val power = battery.power
	Column(Modifier.fillMaxWidth().padding(4.dp)) {
		SideBySide(
			{
				Figure(
					stringResource(if (!battery.plugged) R.string.used_power else if (battery.discharging) R.string.discharging_power else R.string.charging_power), power?.let { context.watts(abs(it)) } ?: stringResource(R.string.unknown),
					input?.let { stringResource(R.string.input_power, context.watts(it)) },
				)
			},
			{ Figure(stringResource(R.string.level), context.percent(battery.level.toDouble()), stringResource(battery.state)) },
		)
		if (trace.values.isNotEmpty()) TraceChart(trace, 3 * FAST, levelColor, Modifier.padding(top = 16.dp, bottom = 16.dp))
		Facts(
			listOfNotNull(
				battery.current?.let { Fact(stringResource(R.string.current), context.amperes(abs(it))) },
				battery.voltage?.let { Fact(stringResource(R.string.voltage), context.volts(it)) },
			),
		)
	}
}

/** Two contents next to each other, or one below the other if the text is large. */
@Composable
private fun SideBySide(first: @Composable () -> Unit, second: @Composable () -> Unit) =
	if (LocalDensity.current.fontScale > LARGE) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
		first()
		second()
	} else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) {
		Box(Modifier.weight(1f)) { first() }
		Box(Modifier.weight(1f)) { second() }
	}

/** A large value with its [name] and a [detail]. */
@Composable
private fun Figure(name: String, value: String, detail: String?) = Column(Modifier.semantics(mergeDescendants = true) {}) {
	Text(name, style = MaterialTheme.typography.titleSmall)
	Text(value, style = MaterialTheme.typography.displaySmallEmphasized)
	if (detail != null) Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
}

private val Battery.state
	get() = when {
		!plugged -> R.string.discharging
		status == BatteryManager.BATTERY_STATUS_FULL -> R.string.full
		discharging -> R.string.plugged_discharging
		status == BatteryManager.BATTERY_STATUS_CHARGING -> R.string.charging
		else -> R.string.not_charging
	}

/** With a charger, the battery is discharged if the phone uses more than it receives. The status is still `CHARGING`. */
private val Battery.discharging get() = (current ?: 0.0) < 0

/** The temperatures of the parts of the phone. */
private fun LazyListScope.heat(live: Live) {
	val limit = live.temperatures?.limit
	val all = listOf(R.string.skin to live.heat.skin, R.string.battery to live.heat.battery, R.string.cpu to live.heat.cpu).filter { it.second.values.isNotEmpty() }
	items(all.size, { all[it].first }) {
		val context = LocalContext.current
		val (name, trace) = all[it]
		val skin = name == R.string.skin
		Temperature(
			it, all.size, stringResource(name), trace, if (name == R.string.battery) 3 * FAST else 3 * SLOW,
			if (!skin) null else if (live.throttled) stringResource(R.string.throttled) else limit?.let { stringResource(R.string.throttled_at, context.wholeDegrees(it)) },
			skin && live.throttled,
		)
	}
}

/** A temperature with its curve. */
@Composable
private fun Temperature(index: Int, count: Int, name: String, trace: Trace, gap: Long, summary: String?, warning: Boolean) = Card(index, count) {
	val context = LocalContext.current
	Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
		Column(Modifier.weight(1f)) {
			Text(name, style = MaterialTheme.typography.bodyLarge)
			if (summary != null) Text(summary, color = if (warning) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
		}
		Sparkline(trace, gap, temperatureColor, Modifier.padding(horizontal = 12.dp).width(72.dp).height(32.dp))
		Text(context.degrees(trace.values.last().second), style = MaterialTheme.typography.titleLargeEmphasized)
	}
}
