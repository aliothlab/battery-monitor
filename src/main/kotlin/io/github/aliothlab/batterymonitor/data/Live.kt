// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.data

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.aliothlab.batterymonitor.core.CpuLoad
import io.github.aliothlab.batterymonitor.core.MINUTE
import io.github.aliothlab.batterymonitor.core.Temperatures
import io.github.aliothlab.batterymonitor.core.Trace
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** An app or a system process with its [share] of the CPU time, in percent. */
data class AppLoad(val owner: Owner, val share: Double)

/** The temperatures of the last minutes in degrees Celsius. */
data class Heat(val skin: Trace = Trace(WINDOW), val battery: Trace = Trace(WINDOW), val cpu: Trace = Trace(WINDOW))

/** The current state of the phone. It is only measured while it is displayed, as this uses energy itself. */
class Live(private val source: Source, private val catalog: Catalog, private val clock: () -> Long = SystemClock::elapsedRealtime) {
	var battery by mutableStateOf(source.battery())
		private set

	/** Power of the battery in W in the same direction as now: into it while a charger is connected, otherwise out of it. */
	var power by mutableStateOf(Trace(WINDOW))
		private set
	var heat by mutableStateOf(Heat())
		private set
	var temperatures by mutableStateOf<Temperatures?>(null)
		private set

	/** Whether the system currently reduces the performance to cool the phone. */
	var throttled by mutableStateOf(false)
		private set

	/** The share of all processes in percent. */
	var load by mutableStateOf<Double?>(null)
		private set
	var apps by mutableStateOf(emptyList<AppLoad>())
		private set

	/** When [load] was measured. */
	private var measured = 0L

	/** The power in W that the phone receives from the charger, or null if unknown. Requires root. */
	var input by mutableStateOf<Double?>(null)
		private set

	/** Updates the state until it is cancelled. */
	suspend fun follow(): Unit = coroutineScope {
		if (clock() - measured > LONGEST) load = null
		launch { repeat(FAST) { measure() } }
		while (source.access() != AccessState.ALLOWED) delay(FAST)
		launch {
			repeat(SLOW) {
				temperatures = attempt { source.temperatures() }
				val now = clock()
				heat = heat.copy(skin = heat.skin.add(now, temperatures?.skin), cpu = heat.cpu.add(now, temperatures?.cpu))
			}
		}
		source.root()?.use { root ->
			launch { repeat(FAST) { input = if (battery?.plugged == true) root.input() else null } }
			show(root.load()) { catalog.owner(it) }
			// The next measurement of the processes takes a while.
			if (load == null) preview()
			while (true) {
				delay(SLOW)
				show(root.load()) { catalog.owner(it) }
			}
		}
		preview()
		delay(SLOW)
		repeat(SAMPLE) { sample() }
	}

	/** Shows the use of the CPU as soon as possible. If the last measurement was long ago, the first one only starts the period of the second one. */
	private suspend fun preview() {
		sample()
		if (load == null) {
			delay(FAST)
			sample()
		}
	}

	private suspend fun sample() = show(attempt { source.load() }) { catalog.owner(it) }

	private suspend fun repeat(interval: Long, action: suspend () -> Unit): Nothing {
		while (true) {
			action()
			delay(interval)
		}
	}

	private fun measure() {
		val last = battery?.plugged
		val battery = source.battery().also { battery = it } ?: return
		val now = clock()
		if (battery.plugged != last) power = power.add(now, null)
		if (battery.settled) power = power.add(now, battery.power?.let { if (battery.plugged) it else -it }?.toFloat())
		heat = heat.copy(battery = heat.battery.add(now, battery.temperature))
		throttled = source.throttled()
	}

	private suspend fun <K> show(all: CpuLoad<K>?, owner: (K) -> Owner) {
		if (all == null) {
			load = null
			return
		}
		// The first measurement also contains the time before.
		if (all.duration !in SHORTEST..LONGEST) return
		val owners = withContext(Dispatchers.IO) { all.shares.map { (key, share) -> AppLoad(owner(key), share) } }
		load = all.total
		measured = clock()
		apps = owners.groupBy({ it.owner }, { it.share }).map { AppLoad(it.key, it.value.sum()) }.sortedByDescending { it.share }
	}

	private suspend fun <T> attempt(read: suspend () -> T) = try {
		read()
	} catch (_: IOException) {
		null
	}
}

/** Length of the displayed curves. */
private const val WINDOW = 5 * MINUTE

/** Time between two measurements of the battery. Fuel gauges measure about once per second. */
const val FAST = 1_000L

/** Time between two measurements that require the system to do more. */
const val SLOW = 5_000L

/** Time between two measurements of the CPU without root. The system adds each one to the battery history, whose size is limited. */
private const val SAMPLE = 10_000L

/** The shortest time for which a measurement of the CPU is meaningful. */
private const val SHORTEST = FAST / 2

/** The longest time for which a measurement of the CPU describes what happens now. */
private const val LONGEST = 30_000L
