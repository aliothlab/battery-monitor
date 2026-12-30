// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.core

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** CPU time in milliseconds of a process. */
data class ProcessTime(val name: String, val cpu: Long)

/**
 * The statistics of the system since [start], when they were last reset. This happens after the battery was mostly charged.
 * [full] is the charge of the full battery in mAh as last estimated by its fuel gauge. [processes] are sorted by their CPU
 * time by UID, with the highest first.
 */
class Statistics(val start: Long?, val full: Int?, val processes: Map<Int, List<ProcessTime>>) {
	companion object {
		/**
		 * Reads the output of `dumpsys batterystats --charged`. It is written by BatteryStats.dumpLocked():
		 *
		 *       Start clock time: 2026-12-24-07-02-11
		 *       Last learned battery capacity: 4900 mAh
		 *       1000:
		 *         Proc surfaceflinger:
		 *           CPU: 9s 570ms usr + 13s 910ms krn ; 0ms fg
		 */
		fun parse(lines: Sequence<String>, zone: ZoneId): Statistics {
			var start: Long? = null
			var full: Int? = null
			val all = HashMap<Int, HashMap<String, Long>>()
			var uid: Int? = null
			var name: String? = null
			for (line in lines) {
				if (line.startsWith("  ") && line.length > 3 && line[2] != ' ') {
					uid = if (line.endsWith(":")) uid(line.substring(2, line.length - 1)) else null
					when {
						line.startsWith(START) -> start = LocalDateTime.parse(line.removePrefix(START), TIME_FORMAT).atZone(zone).toInstant().toEpochMilli()
						line.startsWith(FULL) -> full = line.substring(FULL.length, line.length - UNIT.length).toInt()
					}
				} else if (uid == null) continue
				else if (line.startsWith(PROCESS)) name = line.removePrefix(PROCESS).removeSuffix(":").withoutCpu()
				else if (line.startsWith(TIME)) {
					val time = line.substringBefore(';').split(" + ").sumOf(::milliseconds)
					if (name != null && time > 0) all.getOrPut(uid) { HashMap() }.merge(name, time, Long::plus)
					name = null
				}
			}
			return Statistics(start, full, all.mapValues { (_, times) -> times.map { ProcessTime(it.key, it.value) }.sortedByDescending { it.cpu } })
		}
	}
}

private const val START = "  Start clock time: "
private const val FULL = "  Last learned battery capacity: "
private const val UNIT = " mAh"
private val TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd-HH-mm-ss")
private const val PROCESS = "    Proc "
private const val TIME = "      CPU: "

/** Removes the number of a kernel thread that exists once per CPU, such as `kworker/2:1H-kblockd` and `ksoftirqd/3`. */
fun String.withoutCpu() = replace(WORKER, "")

private val WORKER = Regex("""/u?\d+(:.*)?$""")

/** Reads the output of BatteryStats.formatTimeMs(), such as `1m 37s 960ms`. */
private fun milliseconds(text: String) = PART.findAll(text).sumOf { it.groupValues[1].toLong() * UNITS.getValue(it.groupValues[2]) }

private val PART = Regex("""(\d+)(d|h|ms|m|s)\b""")
private val UNITS = mapOf("d" to 24 * 60 * MINUTE, "h" to 60 * MINUTE, "m" to MINUTE, "s" to 1000L, "ms" to 1L)
