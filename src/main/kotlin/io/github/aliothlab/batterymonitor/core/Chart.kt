// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.core

import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** The displayed part of the history. A tap selects one [slot]. The marks on the time axis have a distance of [mark]. */
enum class Range(val length: Duration?, val slot: Duration, val mark: Duration) {
	DAY(Duration.ofDays(1), Duration.ofHours(1), Duration.ofHours(6)),
	DAYS(Duration.ofDays(3), Duration.ofHours(6), Duration.ofDays(1)),
	ALL(null, Duration.ofDays(1), Duration.ofDays(1));

	/** The part of [all] to display. */
	fun of(all: Period) = if (length == null) all else Period(maxOf(all.end - length.toMillis(), all.start), all.end)
}

/**
 * Local times in [period] with a distance of [step], starting at midnight. They are not evenly spaced when daylight saving
 * time begins or ends.
 */
fun times(period: Period, step: Duration, zone: ZoneId): List<Long> =
	generateSequence(Instant.ofEpochMilli(period.start).atZone(zone).toLocalDate().atStartOfDay()) { it + step }
		.map { it.atZone(zone).toInstant().toEpochMilli() }.dropWhile { it < period.start }.takeWhile { it <= period.end }.distinct().toList()

/** Divides [period] into the parts that can be selected. */
fun slots(period: Period, step: Duration, zone: ZoneId): List<Period> =
	(listOf(period.start) + times(period, step, zone) + period.end).distinct().zipWithNext(::Period)

/** A range that contains all [values], extended to multiples of 10 °C and including 20 to 40 °C. In tenths of a degree. */
fun temperatureRange(values: Iterable<Int>): IntRange {
	val low = minOf(values.minOrNull() ?: LOW, LOW)
	val high = maxOf(values.maxOrNull() ?: HIGH, HIGH)
	return Math.floorDiv(low, STEP) * STEP..Math.ceilDiv(high, STEP) * STEP
}

private const val LOW = 200
private const val HIGH = 400
private const val STEP = 100

/**
 * The values of the battery in [period] as lines, each a list of times and values. They are interrupted while the phone
 * is switched off. At most about four points per column are returned, which looks the same as all points.
 */
fun History.lines(period: Period, columns: Int, value: (Point) -> Int): List<List<Pair<Long, Int>>> {
	val width = maxOf(period.duration / columns, 1)
	val lines = ArrayList<List<Pair<Long, Int>>>()
	var line = ArrayList<Pair<Long, Int>>()
	fun finish() {
		if (line.isNotEmpty()) lines += line.thin(width)
		line = ArrayList()
	}
	for (i in points.indices) {
		val point = points[i]
		if (i < points.lastIndex && points[i + 1].time < period.start) continue
		if (resumed(i)) finish()
		line += point.time to value(point)
		if (point.time > period.end) break
		if (i == points.lastIndex) line += end to value(point)
	}
	finish()
	return lines
}

/** Keeps the first, lowest, highest and last value of each column with a duration of [width]. */
private fun List<Pair<Long, Int>>.thin(width: Long) = groupBy { it.first / width }.values.flatMap { column ->
	if (column.size <= 4) column
	else listOf(column.first(), column.minBy { it.second }, column.maxBy { it.second }, column.last()).distinct().sortedBy { it.first }
}

/** The CPU time of an app in milliseconds in [count] equal parts of [period]. */
fun History.cpu(uid: Int, period: Period, count: Int): List<Long> {
	val sums = DoubleArray(count)
	val width = period.duration.toDouble() / count
	for (work in work) {
		val time = work.cpu[uid] ?: continue
		if (work.period.overlap(period) == 0L) continue
		for (i in 0..<count) {
			val part = Period((period.start + i * width).toLong(), (period.start + (i + 1) * width).toLong())
			sums[i] += time.toDouble() * work.period.overlap(part) / work.period.duration
		}
	}
	return sums.map { it.toLong() }
}
