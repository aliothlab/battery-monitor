// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.core

/**
 * What an app has used: CPU time and time in the foreground in milliseconds, data in bytes, and its [share] of the
 * energy that was used, in percent.
 */
data class AppUse(val uid: Int, val share: Double, val cpu: Long, val data: Long, val foreground: Long)

/**
 * What was recorded in a period. [levels] are the first and last one in percent. [charging] and [parts] are in milliseconds.
 * [used] is the average power in W while the phone was not connected to a charger, and [charged] the power into the battery
 * while it was. They are null if there is too little data. [apps] have used energy and are sorted by their share. [standby] is the share that
 * the phone itself has used with the screen off. [Part.AWAKE] only includes the time with the screen off.
 */
class Summary(
	val hottest: Int,
	val levels: Pair<Int, Int>,
	val charging: Long,
	val used: Double?,
	val charged: Double?,
	val apps: List<AppUse>,
	val standby: Double,
	val parts: Map<Part, Long>,
)

/** Null if nothing was recorded in [period]. */
fun Estimate.summary(period: Period): Summary? {
	val points = history.within(period).ifEmpty { return null }
	val times = history.parts.mapValues { (_, all) -> all.time(period) }
	val energy = energy(period)
	return Summary(
		hottest = points.maxOf { it.temperature },
		levels = points.first().level to points.last().level,
		charging = history.plugged(period).time(period),
		used = history.power(period, false),
		charged = history.power(period, true),
		apps = energy.apps.values.filter { it.share > 0 }.sortedByDescending { it.share },
		standby = energy.standby,
		// The phone is always awake while the screen is on.
		parts = (times + (Part.AWAKE to times.getValue(Part.AWAKE) - times.getValue(Part.SCREEN))).filterValues { it > 0 },
	)
}

/** Index of the point that applies at the start of [period]. */
private fun History.first(period: Period) = points.binarySearch { it.time.compareTo(period.start) }.let { if (it < 0) (-it - 2).coerceAtLeast(0) else it }

/** The points within [period] and the one that applies at its start. */
private fun History.within(period: Period) = points.subList(first(period), points.size).takeWhile { it.time <= period.end }

/** What has flowed into or out of the battery: [charge] in mAh, [energy] in Wh, and the time in milliseconds. */
class Flow(val charge: Double, val energy: Double, val time: Long)

/** The flow out of the battery in [period], or into it while the phone was [plugged] in, measured by its charge counter. */
fun History.flow(period: Period, plugged: Boolean): Flow {
	var charge = 0.0
	var energy = 0.0
	var time = 0L
	for (i in first(period)..<points.lastIndex) {
		val from = points[i]
		val to = points[i + 1]
		if (from.time >= period.end) break
		val span = validity(i)
		val part = span.overlap(period)
		if (from.plugged != plugged || part == 0L || from.charge == 0 || to.charge == 0) continue
		val change = (if (plugged) to.charge - from.charge else from.charge - to.charge) * part.toDouble() / span.duration
		charge += change
		energy += change * from.voltage / 1e6
		time += part
	}
	return Flow(charge, energy, time)
}

/**
 * Average power in W in the parts of [period] in which the phone was [plugged] in or not. Null if there is too little data:
 * The charge counter has steps of a few mAh, about 10 mWh. This limits the error to 10 %.
 */
fun History.power(period: Period, plugged: Boolean): Double? = flow(period, plugged).run { if (energy >= .1) energy / (time / HOUR) else null }

/** The time in [period] that is covered by these sorted periods. */
fun List<Period>.time(period: Period): Long {
	var i = binarySearch { it.end.compareTo(period.start) }.let { if (it < 0) -it - 1 else it }
	var sum = 0L
	while (i < size && this[i].start < period.end) sum += this[i++].overlap(period)
	return sum
}

/** When the phone was connected to a charger in [period]. */
fun History.plugged(period: Period): List<Period> {
	val all = ArrayList<Period>()
	for (i in points.indices) {
		if (!points[i].plugged) continue
		val part = validity(i)
		if (part.overlap(period) == 0L) continue
		if (all.lastOrNull()?.end == part.start) all[all.size - 1] = Period(all.last().start, part.end) else all += part
	}
	return all
}

/** A period in which the battery was warm. [temperature] is the highest one. */
data class Peak(val period: Period, val temperature: Int)

/**
 * The warmest parts of [period], at most [count], with the highest temperature first. Each one starts when the temperature
 * began to rise, so that it includes the causes, and ends when it has dropped by [DROP] again.
 */
fun History.peaks(period: Period, count: Int): List<Peak> {
	val points = within(period).ifEmpty { return emptyList() }
	val usual = points.map { it.temperature }.sorted()[points.size / 2]
	val peaks = ArrayList<Peak>()
	val taken = BooleanArray(points.size)
	for (top in points.indices.sortedByDescending { points[it].temperature }) {
		val highest = points[top].temperature
		if (peaks.size == count || highest < usual + RISE) break
		if (taken[top]) continue
		var low = top
		var from = top
		while (from > 0 && !taken[from - 1] && points[from - 1].temperature <= points[low].temperature + DROP) if (points[--from].temperature < points[low].temperature) low = from
		// The temperature may have been almost constant before.
		from = (low..top).last { points[it].temperature <= points[low].temperature + CONSTANT }
		var to = top
		while (to < points.lastIndex && !taken[to + 1] && points[to + 1].temperature >= highest - DROP) to++
		taken.fill(true, from, to + 1)
		// Otherwise, it is the slope of a warmer one.
		if (highest - points[low].temperature >= RISE) peaks += Peak(Period(maxOf(points[from].time, period.start), minOf(points.getOrNull(to + 1)?.time ?: end, period.end)), highest)
	}
	return peaks
}

/** In tenths of a degree Celsius. */
private const val RISE = 50
private const val DROP = 20
private const val CONSTANT = 5
