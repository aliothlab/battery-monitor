// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.data

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.aliothlab.batterymonitor.core.Estimate
import io.github.aliothlab.batterymonitor.core.Gauge
import io.github.aliothlab.batterymonitor.core.History
import io.github.aliothlab.batterymonitor.core.MINUTE
import io.github.aliothlab.batterymonitor.core.Statistics
import java.io.IOException
import java.util.TreeSet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** A process with its [share] of the CPU time of all processes with the same UID, in percent. [label] is null if its purpose is unknown. */
class NamedProcess(val name: String, val label: String?, val share: Double)

/** The records of the system at one time. */
class Records(
	val history: History,
	val estimate: Estimate,
	val statistics: Statistics,
	/** In mAh. */
	val ratedCapacity: Int?,
	/** How often the battery has been charged. */
	val cycles: Int?,
	private val apps: Map<Int, AppInfo>,
	private val processes: Map<Int, List<NamedProcess>>,
) {
	/** Whether [uid] has used the phone. */
	operator fun contains(uid: Int) = uid in apps

	fun app(uid: Int) = apps.getValue(uid)

	/** The charge of the full battery in mAh. */
	val fullCharge = history.fullCharge ?: statistics.full

	fun processes(uid: Int) = processes[uid].orEmpty()
}

/** The records displayed by the pages. They are only updated while the app is visible. */
class Store(private val source: Source, private val catalog: Catalog) {
	var allowed by mutableStateOf(source.allowed())
		private set
	var records by mutableStateOf<Records?>(null)
		private set

	var gauge by mutableStateOf<Gauge?>(null)
		private set

	/** Whether the last attempt to read the records has failed. */
	var failed by mutableStateOf(false)
		private set
	private var loaded = -REFRESH

	/** Waits until the app is allowed to read the records. */
	suspend fun access() {
		while (!allowed) {
			delay(SECOND)
			allowed = source.allowed()
		}
	}

	/** Updates the records until it is cancelled. */
	suspend fun follow() {
		access()
		// Not updated while they were not displayed.
		if (SystemClock.elapsedRealtime() - loaded >= MINUTE) loaded = -REFRESH
		while (true) {
			if (SystemClock.elapsedRealtime() - loaded >= REFRESH) load()
			delay(MINUTE)
		}
	}

	suspend fun load() {
		failed = false
		try {
			records = coroutineScope {
				val statistics = async { source.statistics() }
				val capacity = async { source.ratedCapacity() }
				read(source.history(), statistics.await(), capacity.await())
			}
			loaded = SystemClock.elapsedRealtime()
		} catch (_: IOException) {
			failed = true
		}
	}

	private suspend fun read(history: History, statistics: Statistics, ratedCapacity: Int?) = withContext(Dispatchers.IO) {
		val uids = history.foreground.mapTo(TreeSet()) { it.uid }
		for (work in history.work) uids += work.cpu.keys + work.data.keys
		val found = uids.associateWith { catalog.find(it, statistics.processes[it]?.first()?.name, history.packages[it]) }
		val combined = found.combined()
		val all = history.combine(combined)
		Records(
			all, Estimate(all), statistics, ratedCapacity, source.cycles(), found.entries.associate { (uid, info) -> combined.getValue(uid) to info },
			statistics.processes.mapValues { (_, all) ->
				val sum = all.sumOf { it.cpu }
				all.take(PROCESSES).map { NamedProcess(it.name, catalog.owner(it.name).label.takeIf { label -> label != it.name }, it.cpu * 100.0 / sum) }
			},
		)
	}

	suspend fun readGauge() {
		gauge = source.root()?.use { it.gauge() } ?: gauge
	}

	/** Returns whether root access has been granted. */
	suspend fun allow(): Boolean {
		val granted = source.root()?.use { it.allow() } == true
		allowed = source.allowed()
		return granted && allowed
	}

	private companion object {
		const val SECOND = 1_000L
		const val REFRESH = 5 * MINUTE

		/** Number of processes to display for each app. */
		const val PROCESSES = 20
	}
}
