// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.data

import android.Manifest
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.edit
import io.github.aliothlab.batterymonitor.core.CpuLoad
import io.github.aliothlab.batterymonitor.core.CurrentSign
import io.github.aliothlab.batterymonitor.core.Gauge
import io.github.aliothlab.batterymonitor.core.History
import io.github.aliothlab.batterymonitor.core.HistoryParser
import io.github.aliothlab.batterymonitor.core.PER_USER
import io.github.aliothlab.batterymonitor.core.Statistics
import io.github.aliothlab.batterymonitor.core.Temperatures
import io.github.aliothlab.batterymonitor.core.chargerPower
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.time.ZoneId
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

/**
 * The battery now. [temperature] is in degrees Celsius, [current] in A and [voltage] in V. The current is positive if it flows
 * into the battery. They are null if unknown. If the measurement is not [settled], the current can still be the one from before a
 * charger was connected or disconnected.
 */
data class Battery(val level: Int, val status: Int, val plugged: Boolean, val temperature: Float, val current: Double?, val voltage: Double?, val settled: Boolean = true) {
	/** In W, with the same sign as the current. */
	val power = if (current != null && voltage != null) current * voltage else null
}

/** Whether the system lets the app read its data, as decided by DumpUtils.checkDumpAndUsageStatsPermission(). */
enum class AccessState {
	ALLOWED,

	/** One of the [PERMISSIONS] is missing. */
	DENIED,

	/** The user has turned off usage access in the settings, which has priority over the permission. */
	OFF,
}

/** The battery data of the system. */
interface Source {
	fun access(): AccessState

	/** Does not require permissions. */
	fun battery(): Battery?

	/** Whether the system reduces the performance to cool the phone. Does not require permissions. */
	fun throttled(): Boolean

	/** How often the battery has been charged, or null if unknown. Does not require permissions. */
	fun cycles(): Int?

	/** What the CPU has been doing since the last measurement, by UID. Null if the phone does not provide this. */
	suspend fun load(): CpuLoad<Int>?

	suspend fun history(): History

	suspend fun statistics(): Statistics

	/** The capacity of the battery in mAh according to the manufacturer, or null if unknown. */
	suspend fun ratedCapacity(): Int?

	suspend fun temperatures(): Temperatures

	/** Asks for root access. Null if it is not granted. */
	suspend fun root(): Root?
}

/** What requires root access. All results are null if the phone does not provide them. */
interface Root : Closeable {
	/** Grants the [PERMISSIONS] and returns whether this was successful. */
	suspend fun allow(): Boolean

	suspend fun gauge(): Gauge?

	/** The power in W that the phone receives from the charger by cable. */
	suspend fun input(): Double?

	/** What the CPU has been doing in the last seconds, by process. */
	suspend fun load(): CpuLoad<String>?
}

/** They can only be granted with adb or root. The settings do not grant PACKAGE_USAGE_STATS, they can only deny its use. */
val PERMISSIONS = listOf(Manifest.permission.DUMP, Manifest.permission.PACKAGE_USAGE_STATS)

/** Grants the [PERMISSIONS] to this app. */
val Context.grant: String
	get() = PERMISSIONS.joinToString(" && ") { "pm grant --user ${applicationInfo.uid / PER_USER} $packageName $it" }

class AndroidSource(private val context: Context) : Source {
	private val manager = context.getSystemService(BatteryManager::class.java)
	private val ops = context.getSystemService(AppOpsManager::class.java)
	private val preferences = context.getSharedPreferences("battery", Context.MODE_PRIVATE)
	private val sign = CurrentSign(preferences.getInt(SIGN, 0))

	override fun access() = when {
		PERMISSIONS.any { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED } -> AccessState.DENIED
		ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, context.applicationInfo.uid, context.packageName) in listOf(AppOpsManager.MODE_ALLOWED, AppOpsManager.MODE_DEFAULT) -> AccessState.ALLOWED
		else -> AccessState.OFF
	}

	private fun state() = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))

	override fun battery(): Battery? {
		val state = state() ?: return null
		val status = state.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
		val plugged = state.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
		val current = property(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
		return Battery(
			level = state.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / state.getIntExtra(BatteryManager.EXTRA_SCALE, 100),
			status = status,
			plugged = plugged,
			temperature = state.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f,
			settled = current == null || settled(plugged, current),
			current = current?.let { if (sign.value != 0) it * sign.value else if (status == BatteryManager.BATTERY_STATUS_CHARGING) abs(it) else -abs(it) }?.div(1e6),
			voltage = state.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0).takeIf { it > 0 }?.let { it / 1e3 },
		)
	}

	/** Remembers the sign of the current, as it can take a while to find out while a charger is connected. */
	private fun settled(plugged: Boolean, current: Long): Boolean {
		val before = sign.value
		return sign.add(SystemClock.elapsedRealtime(), plugged, current, property(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER) ?: 0).also {
			if (sign.value != before) preferences.edit { putInt(SIGN, sign.value) }
		}
	}

	private fun property(id: Int) = manager.getLongProperty(id).takeIf { it != Long.MIN_VALUE }

	override fun cycles() = state()?.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, 0)?.takeIf { it > 0 }

	override suspend fun load() = dump("batterystats", "--sample") { CpuLoad.parseSample(it.bufferedReader().lineSequence(), CPUS) }

	override suspend fun root(): Root? = RootShell.open()?.let(::AndroidRoot)

	override fun throttled() = context.getSystemService(PowerManager::class.java).currentThermalStatus > PowerManager.THERMAL_STATUS_NONE

	override suspend fun history() = dump("batterystats", "--history", "-v") { HistoryParser(System.currentTimeMillis(), ZoneId.systemDefault()).parse(it.bufferedReader()) }

	override suspend fun statistics() = dump("batterystats", "--charged") { Statistics.parse(it.bufferedReader().lineSequence(), ZoneId.systemDefault()) }

	override suspend fun ratedCapacity() = dump("batterystats", "--power-profile") { ratedCapacity(it.bufferedReader().lineSequence()) } ?: PIXEL_CAPACITIES[Build.DEVICE]

	override suspend fun temperatures() = dump("thermalservice") { Temperatures.parse(it.bufferedReader().lineSequence()) }

	/** Throws [IOException] if the output cannot be read, for example because a permission is missing. */
	private suspend fun <T> dump(vararg args: String, read: (InputStream) -> T): T = runInterruptible(Dispatchers.IO) {
		val process = ProcessBuilder("/system/bin/dumpsys", "-t", TIMEOUT, *args).redirectError(NOTHING).start()
		try {
			process.outputStream.close()
			process.inputStream.use(read).also { if (process.waitFor() != 0) throw IOException("dumpsys ${args.first()}") }
		} catch (e: IllegalArgumentException) {
			throw IOException(e)
		} finally {
			process.destroy()
		}
	}

	private companion object {
		/** In seconds. The default of 10 is too short for a long history. */
		const val TIMEOUT = "60"
		val NOTHING = File("/dev/null")
		const val SIGN = "current_sign"
	}

	/** The files are defined by the manufacturer. They are only readable by the system and root. */
	private inner class AndroidRoot(private val shell: RootShell) : Root, Closeable by shell {
		private val xiaomi = Build.MANUFACTURER == "Xiaomi"

		override suspend fun allow() = shell.run(context.grant) != null

		override suspend fun gauge() = if (xiaomi) shell.run("cd /sys/class/xm_power/fg_master && grep . ${Gauge.DESIGN} ${Gauge.CELL}")?.let(Gauge::parse) else null

		override suspend fun input() = if (xiaomi) shell.run("cd /sys/class/power_supply/usb && cat current_now voltage_now")?.let(::chargerPower) else null

		// The system only measures the use of the CPU when it needs it. The first request makes it do so, as no process has this ID.
		override suspend fun load() = shell.run("dumpsys meminfo 0 > /dev/null; dumpsys cpuinfo")?.let { CpuLoad.parse(it.lineSequence(), CPUS) }
	}
}

private val CPUS = Runtime.getRuntime().availableProcessors()
