// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.core

import java.io.BufferedReader
import java.time.Instant
import java.time.LocalDateTime
import java.time.Year
import java.time.ZoneId

/**
 * Reads the output of `dumpsys batterystats --history -v`, which is written by BatteryStats.HistoryPrinter and
 * PowerStats.formatForBatteryHistory(). Each record contains the local time and what has changed:
 *
 *     12-30 08:21:17.315 100 c0500020 status=charging plug=ac temp=250 volt=5000 charge=1046 +screen +top=u0a129:"com.example"
 *                     Stats: duration=60000 cpu=steps: [3243, 0] clusters: [0, 0] usage: 3252
 *                        u0a130: time: [2028, 12]
 *
 * [clock] is the current time.
 */
class HistoryParser(private val clock: Long, private val zone: ZoneId) {
	private val points = ArrayList<Point>()
	private val parts = Part.entries.associateWith { ArrayList<Period>() }
	private val foreground = ArrayList<Foreground>()
	private val work = ArrayList<Work>()
	private val breaks = ArrayList<Period>()
	private val fulls = ArrayList<Full>()
	private val packages = HashMap<Int, String>()

	/** Time of the current record. */
	private var now = Long.MIN_VALUE

	private var level = UNKNOWN
	private var temperature = UNKNOWN
	private var voltage = UNKNOWN
	private var charge = 0
	private var plugged = false

	/** Whether the battery has become full in the current record. */
	private var full = false
	private val active = HashMap<Part, Long>()
	private var top: Pair<Int, Long>? = null

	/** Time of the last point before the phone was switched off. */
	private var off: Long? = null

	private var stats: Stats? = null

	/** The statistics that are being read. */
	private class Stats(val period: Period, val cpu: Boolean) {
		val uids = HashMap<Int, Long>()
	}

	/** Throws [IllegalArgumentException] if the output is an error or incomplete. */
	fun parse(reader: BufferedReader): History {
		require(reader.readLine().orEmpty().startsWith(TITLE)) { "no battery history" }
		reader.forEachLine { line ->
			when {
				isRecord(line) -> record(line)
				line.startsWith(STATS, line.indent()) -> stats(line)
				stats != null && line.startsWith(INDENT) -> use(line)
				line.startsWith(TIMEOUT) -> throw IllegalArgumentException("timeout")
			}
		}
		save()
		now = maxOf(now, clock)
		finish()
		return History(points, parts, foreground, work, breaks, fulls, now, packages)
	}

	private fun String.indent() = indexOfFirst { it != ' ' }.coerceAtLeast(0)

	private fun isRecord(line: String) = line.length > AFTER_TIME && line[2] != ' ' && line[4] == '-' && line[7] == ' ' && line[10] == ':' && line[16] == '.'

	/** Local hours of the output and their time. */
	private val hours = HashMap<String, Long>()

	/** Reads `MM-dd HH:mm:ss.SSS`. The year is the last one that is not in the future. */
	private fun time(line: String): Long {
		fun number(from: Int, to: Int): Int {
			var value = 0
			for (i in from..<to) value = value * 10 + (line[i] - '0')
			return value
		}
		val hour = hours.getOrPut(line.substring(2, 10)) {
			val year = LocalDateTime.ofInstant(Instant.ofEpochMilli(clock), zone).year
			generateSequence(year) { it - 1 }.firstNotNullOf { hour(it, number(2, 4), number(5, 7), number(8, 10)) }
		}
		return hour + number(11, 13) * MINUTE + number(14, 16) * 1000 + number(17, 20)
	}

	private fun hour(year: Int, month: Int, day: Int, hour: Int): Long? {
		if (month == 2 && day == 29 && !Year.isLeap(year.toLong())) return null
		val local = LocalDateTime.of(year, month, day, hour, 0)
		return local.atZone(zone).toInstant().toEpochMilli().takeIf { it <= clock + DAY }
	}

	private fun record(line: String) {
		save()
		// If the clock was set back, the order of the records is still correct. Records in the future are from before.
		val time = time(line)
		if (time <= clock) now = maxOf(now, time)
		if (!line[AFTER_TIME].isDigit()) return command(line)
		var changed = false
		var at = AFTER_TIME
		while (at < line.length) {
			val end = token(line, at)
			changed = if (at == AFTER_TIME) level(line, end) else field(line, at, end) || changed
			at = end + 1
		}
		if (changed && temperature != UNKNOWN) point()
		if (full && charge > 0) fulls += Full(now, charge)
		full = false
	}

	private fun point() {
		off?.let { breaks += Period(it, maxOf(now, it + 1)) }
		off = null
		points += Point(maxOf(now, points.lastOrNull()?.time ?: now), level, temperature, voltage, charge, plugged)
	}

	/** The end of the token at [from]. Names are quoted and can contain spaces. */
	private fun token(line: String, from: Int): Int {
		var quoted = false
		for (i in from..<line.length) when (line[i]) {
			'"' -> quoted = !quoted
			' ' -> if (!quoted) return i
		}
		return line.length
	}

	private fun command(line: String) {
		when {
			// All states are repeated after a reset.
			line.startsWith("RESET", AFTER_TIME) -> finish()
			line.startsWith("START", AFTER_TIME) || line.startsWith("SHUTDOWN", AFTER_TIME) -> {
				finish()
				if (off == null) off = points.lastOrNull()?.time
				temperature = UNKNOWN
			}
		}
	}

	/** Returns whether the level has changed. */
	private fun level(line: String, end: Int): Boolean {
		val value = line.substring(AFTER_TIME, end).toIntOrNull() ?: return false
		return (value != level).also { level = value }
	}

	/** Returns whether the battery has changed. */
	private fun field(line: String, from: Int, to: Int): Boolean {
		val first = line[from]
		if (first == '+' || first == '-') {
			if (line.startsWith("top=", from + 1)) top(line, from + 5, to, first == '+') else part(line.substring(from + 1, to), first == '+')
			return false
		}
		val equals = line.indexOf('=', from).takeIf { it in from..<to } ?: return false
		fun value() = line.substring(equals + 1, to)
		when (line.substring(from, equals)) {
			"temp" -> temperature = value().toIntOrNull() ?: return false
			"volt" -> voltage = value().toIntOrNull() ?: return false
			"charge" -> charge = value().toIntOrNull() ?: return false
			"plug" -> plugged = value() != "none"
			"status" -> {
				full = value() == "full"
				return false
			}
			"phone_signal_strength" -> {
				part(Part.WEAK_SIGNAL.code, value() == Part.WEAK_SIGNAL.code)
				return false
			}
			// without a sign after a reset
			"top" -> {
				top(line, equals + 1, to, true)
				return false
			}
			else -> return false
		}
		return true
	}

	/** `u0a129:"com.example"` */
	private fun top(line: String, from: Int, to: Int, entered: Boolean) {
		leave()
		if (!entered) return
		val uid = uid(line, from) ?: return
		top = uid to now
		packages[uid] = line.substring(line.indexOf(':', from) + 1, to).trim('"')
	}

	private fun leave() {
		top?.let { (uid, since) -> if (now > since) foreground += Foreground(uid, Period(since, now)) }
		top = null
	}

	private fun part(name: String, on: Boolean) {
		val part = PARTS[name] ?: return
		if (on) active.putIfAbsent(part, now) else active.remove(part)?.let { if (now > it) parts.getValue(part) += Period(it, now) }
	}

	/** Ends all states. */
	private fun finish() {
		leave()
		for (part in active.keys.toList()) part(part.code, false)
	}

	/** `Stats: duration=60000 cpu=…` */
	private fun stats(line: String) {
		save()
		val from = line.indent() + STATS.length
		val space = line.indexOf(' ', from)
		val duration = line.substring(from, maxOf(space, from)).toLongOrNull() ?: return
		val name = line.substring(space + 1, line.indexOf('=', space).coerceAtLeast(space + 1))
		if (name == "cpu" || name == "wifi" || name == "mobile_radio") stats = Stats(Period(now - duration, now), name == "cpu")
	}

	/** `u0a130: time: [2028, 12]` or `u0a130: rx-pkts: 4 rx-B: 376 tx-pkts: 12 tx-B: 856` */
	private fun use(line: String) {
		val stats = stats ?: return
		val from = line.indent()
		val uid = uid(line, from) ?: return
		val value = if (stats.cpu) line.sum("time: ") else line.sum("rx-B: ") + line.sum("tx-B: ")
		if (value > 0) stats.uids.merge(uid, value, Long::plus)
	}

	/** Saves the statistics that have been read. */
	private fun save() {
		stats?.takeIf { it.uids.isNotEmpty() && it.period.duration > 0 }?.let { work += if (it.cpu) Work(it.period, cpu = it.uids) else Work(it.period, data = it.uids) }
		stats = null
	}

	/** The UID before the next colon after [from]. */
	private fun uid(line: String, from: Int) = line.indexOf(':', from).let { if (it < 0) null else uids.getOrPut(line.substring(from, it)) { uid(line.substring(from, it)) } }

	private val uids = HashMap<String, Int?>()

	private companion object {
		const val TITLE = "Battery History"
		const val STATS = "Stats: duration="
		const val INDENT = "          "
		/** Written by dumpsys. */
		const val TIMEOUT = "*** SERVICE "
		const val AFTER_TIME = 21
		const val UNKNOWN = Int.MIN_VALUE
		const val DAY = 24 * 60 * MINUTE
		val PARTS = Part.entries.associateBy { it.code }
	}
}

const val MINUTE = 60_000L
