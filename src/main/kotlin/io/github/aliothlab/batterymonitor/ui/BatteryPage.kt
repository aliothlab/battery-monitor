// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.aliothlab.batterymonitor.R
import io.github.aliothlab.batterymonitor.core.Gauge
import io.github.aliothlab.batterymonitor.data.Records
import io.github.aliothlab.batterymonitor.data.Store

/** How much charge the battery holds compared to its rated capacity. */
@Composable
fun BatteryPage(store: Store, open: (Page) -> Unit, retry: () -> Unit) {
	val loaded = store.records != null
	LaunchedEffect(loaded) { if (loaded) store.readGauge() }
	TabPage(R.string.battery, open) {
		records(store, retry) {
			val full = it.fullCharge
			if (full == null) item(key = "empty") { Message(stringResource(R.string.empty)) } else capacity(full, it, store.gauge)
		}
	}
}

private fun LazyListScope.capacity(full: Int, records: Records, gauge: Gauge?) {
	val fulls = records.history.fulls.takeLast(FULLS).asReversed()
	val losses = if (gauge == null) emptyList() else listOf(R.string.reserved to gauge.cell - full, R.string.aged to gauge.design - gauge.cell).filter { it.second > 0 }
	item(key = "capacity") {
		val context = LocalContext.current
		// The system can contain the capacity of another version of the battery.
		val rated = gauge?.design ?: records.ratedCapacity
		Card(0, 1) {
			Column(Modifier.fillMaxWidth().padding(4.dp).semantics(mergeDescendants = true) {}) {
				Text(stringResource(if (fulls.isEmpty()) R.string.system_estimate else R.string.full_charge), style = MaterialTheme.typography.titleSmall)
				Text(context.charge(full), style = MaterialTheme.typography.displaySmallEmphasized)
				if (rated != null) {
					Meter((listOf(full to levelColor) + losses.map { it.second to lossColor(it.first) }).map { (charge, color) -> charge.toFloat() / rated to color }, Modifier.padding(top = 8.dp, bottom = 10.dp))
					Text(stringResource(R.string.of_rated, context.percent(full * 100.0 / rated), context.charge(rated)), style = MaterialTheme.typography.bodyMedium)
				}
			}
		}
	}
	if (losses.isNotEmpty()) item(key = "gap") { Gap() }
	items(losses.size, { losses[it].first }) {
		val context = LocalContext.current
		val (name, charge) = losses[it]
		val color = lossColor(name)
		Row(it, losses.size, stringResource(name), context.charge(charge), context.share(charge * 100.0 / gauge!!.design), { Box(Modifier.size(12.dp).background(color, CircleShape)) })
	}
	records.cycles?.let {
		item(key = "cycles") {
			Column {
				Gap()
				Row(0, 1, stringResource(R.string.cycles), LocalContext.current.number(it.toDouble(), 0))
			}
		}
	}
	if (fulls.isNotEmpty()) item(key = "fulls") { GroupLabel(stringResource(R.string.fulls)) }
	items(fulls.size, { "full ${fulls[it].time}" }) {
		val context = LocalContext.current
		Row(it, fulls.size, context.titleTime(fulls[it].time), context.charge(fulls[it].charge))
	}
}

@Composable
private fun lossColor(name: Int) = if (name == R.string.reserved) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outline

/** Number of measurements to display. */
private const val FULLS = 10
