// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.core

/** A period in milliseconds since the epoch. */
data class Period(val start: Long, val end: Long) {
	val duration get() = end - start

	/** The time shared with [other]. */
	fun overlap(other: Period) = (minOf(end, other.end) - maxOf(start, other.start)).coerceAtLeast(0)
}

/** The battery at one time. [temperature] is in tenths of a degree Celsius, [voltage] in mV, and [charge] in mAh or 0 if unsupported. */
data class Point(val time: Long, val level: Int, val temperature: Int, val voltage: Int, val charge: Int, val plugged: Boolean)

/** When the battery became full, with its [charge] in mAh. */
data class Full(val time: Long, val charge: Int)

/** Parts of the device whose use is recorded, with their names in the history. */
enum class Part(val code: String) {
	SCREEN("screen"),
	/** The CPU is not suspended. */
	AWAKE("running"),
	CALL("phone_in_call"), CAMERA("camera"), VIDEO("video"), AUDIO("audio"), GPS("gps"), FLASHLIGHT("flashlight"),
	/** Weak reception of the mobile network, which increases the transmission power. Recorded as `phone_signal_strength`. */
	WEAK_SIGNAL("poor"),
}

/** The app in the foreground. */
data class Foreground(val uid: Int, val period: Period)

/** What apps have used in [period]: CPU time in milliseconds and data in bytes, by UID. */
class Work(val period: Period, val cpu: Map<Int, Long> = emptyMap(), val data: Map<Int, Long> = emptyMap())

/**
 * The battery history of the system, oldest first. [breaks] are the times when the phone was switched off. The last
 * point is valid until [end].
 */
class History(
	val points: List<Point>,
	val parts: Map<Part, List<Period>>,
	val foreground: List<Foreground>,
	val work: List<Work>,
	val breaks: List<Period>,
	val fulls: List<Full>,
	val end: Long,
	/** The name of the app that was last in the foreground with each UID. It is also known if the app was removed. */
	val packages: Map<Int, String> = emptyMap(),
) {
	/** Null if nothing has been recorded. */
	val period = points.firstOrNull()?.let { Period(it.time, end) }

	/**
	 * The charge of the full battery in mAh: the median of the measurements, as single ones can be wrong by several percent.
	 * Null if it was never full.
	 */
	val fullCharge = fulls.map { it.charge }.sorted().let { it.getOrNull(it.size / 2) }
	private val gaps = breaks.mapTo(HashSet()) { it.end }

	/** Whether the point at [index] is the first one after the phone was switched on. */
	fun resumed(index: Int) = points[index].time in gaps

	/** The time during which the point at [index] applies. */
	fun validity(index: Int) = Period(
		points[index].time,
		when {
			index == points.lastIndex -> end
			resumed(index + 1) -> points[index].time
			else -> points[index + 1].time
		},
	)

	/** Replaces the UIDs by those in [others], for example to combine several apps. */
	fun combine(others: Map<Int, Int>): History {
		fun combine(use: Map<Int, Long>) = HashMap<Int, Long>().apply { for ((uid, value) in use) merge(others[uid] ?: uid, value, Long::plus) }
		return History(
			points, parts, foreground.map { it.copy(uid = others[it.uid] ?: it.uid) }, work.map { Work(it.period, combine(it.cpu), combine(it.data)) }, breaks, fulls, end,
			packages.mapKeys { (uid, _) -> others[uid] ?: uid },
		)
	}
}
