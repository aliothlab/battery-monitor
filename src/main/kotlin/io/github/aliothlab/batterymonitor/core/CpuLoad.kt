// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.core

/** How busy the CPU was in the last [duration] milliseconds: the share of its time that was used in [total], and by whom, in percent. [K] is the name of a process or a UID. */
data class CpuLoad<K>(val duration: Long, val total: Double, val shares: Map<K, Double>) {
	companion object {
		/**
		 * Reads the output of `dumpsys cpuinfo`, which is written by ProcessCpuTracker.printCurrentState():
		 *
		 *     CPU usage from 5012ms to 10ms ago (2026-12-30 12:00:00.000 to 2026-12-30 12:00:05.002):
		 *       12% 1234/com.example: 8% user + 4% kernel / faults: 5 minor
		 *     9.5% TOTAL: 5.1% user + 3.4% kernel + 1% iowait
		 *
		 * A process that keeps one of the [cpus] busy has 100 %, but the total refers to all of them. The CPU is idle
		 * while it waits for the storage (`iowait`). Null if there is no measurement.
		 */
		fun parse(lines: Sequence<String>, cpus: Int): CpuLoad<String>? {
			var duration: Long? = null
			var total: Double? = null
			val shares = HashMap<String, Double>()
			for (line in lines) {
				PERIOD.find(line)?.let { duration = it.groupValues[1].toLong() - it.groupValues[2].toLong() }
				TOTAL.find(line)?.let { total = it.groupValues[1].toDouble() - (it.groupValues[2].toDoubleOrNull() ?: 0.0) }
				PROCESS.find(line)?.let { shares.merge(it.groupValues[2].withoutCpu(), it.groupValues[1].toDouble() / cpus, Double::plus) }
			}
			return CpuLoad(duration ?: return null, total ?: return null, shares)
		}

		/**
		 * Reads the output of `dumpsys batterystats --sample`, which is written by PowerStats.dump() for each component:
		 *
		 *     cpu (1)
		 *       duration=5002
		 *       steps: [3243, 0] clusters: [0, 0] usage: 5002
		 *       UID u0a130: time: [2028, 12]
		 *     wakelock (12)
		 *
		 * The times are in milliseconds. Null if the phone does not measure them.
		 */
		fun parseSample(lines: Sequence<String>, cpus: Int): CpuLoad<Int>? {
			val cpu = lines.dropWhile { !it.startsWith("cpu (") }.drop(1).takeWhile { it.startsWith(" ") }.map { it.trim() }.toList()
			val duration = cpu.firstOrNull()?.removePrefix("duration=")?.toLongOrNull()?.takeIf { it > 0 } ?: return null
			val times = cpu.filter { it.startsWith(UID) }.mapNotNull { line -> uid(line.substring(UID.length).substringBefore(':'))?.let { it to line.sum("time: ") } }
			val shares = times.groupBy({ it.first }, { it.second * 100.0 / duration / cpus }).mapValues { it.value.sum() }
			return CpuLoad(duration, shares.values.sum(), shares)
		}

		private val PERIOD = Regex("""^CPU usage from (\d+)ms to (\d+)ms ago""")
		private val TOTAL = Regex("""^([\d.]+)% TOTAL: (?:.* ([\d.]+)% iowait)?""")

		/** Processes that were started or ended have a sign. The name can contain spaces and colons. */
		private val PROCESS = Regex("""^ [ +-]([\d.]+)% \d+/(.+): [\d.]+% user \+ """)
		private const val UID = "UID "
	}
}
