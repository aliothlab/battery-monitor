// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor

import io.github.aliothlab.batterymonitor.core.Foreground
import io.github.aliothlab.batterymonitor.core.Full
import io.github.aliothlab.batterymonitor.core.History
import io.github.aliothlab.batterymonitor.core.MINUTE
import io.github.aliothlab.batterymonitor.core.Part
import io.github.aliothlab.batterymonitor.core.Period
import io.github.aliothlab.batterymonitor.core.Point
import io.github.aliothlab.batterymonitor.core.Work
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlin.random.Random

/** What happens from [start] to [end] on a day. [cpu] is the CPU load of the app, and [data] are MB per minute. [parts] are used for a number of minutes. */
private class Activity(start: String, end: String, val uid: Int, val cpu: Double, val data: Double = .2, val parts: Map<Part, Int> = emptyMap(), val screen: Boolean = true) {
	val minutes = start.minute..<end.minute
}

private val String.minute get() = LocalTime.parse(this).toSecondOfDay() / 60

private const val SYSTEM = 1_000
private const val CAPACITY = 4_740.0

private val WEEKDAY = listOf(
	Activity("07:30", "07:45", CHAT, .25), Activity("08:20", "08:55", MAPS, .75, 1.5, mapOf(Part.GPS to 33)), Activity("09:40", "09:50", CHAT, .25), Activity("11:10", "11:35", BROWSER, .5, 2.0),
	Activity("12:20", "12:50", VIDEO, .55, 14.0, mapOf(Part.VIDEO to 27, Part.AUDIO to 28)), Activity("14:00", "14:42", CHAT, 1.25, 9.0, mapOf(Part.CAMERA to 24, Part.AUDIO to 36, Part.CALL to 35)), Activity("15:30", "15:38", MAIL, .2),
	Activity("16:20", "16:40", BROWSER, .5, 2.0), Activity("17:50", "18:30", MUSIC, .06, .9, mapOf(Part.AUDIO to 40), screen = false), Activity("19:10", "19:35", SHOP, .6, 3.0),
	Activity("20:15", "21:25", VIDEO, .5, 16.0, mapOf(Part.VIDEO to 64, Part.AUDIO to 66)),
)
private val WEEKEND = listOf(
	Activity("09:10", "09:40", CHAT, .25), Activity("10:30", "11:40", GAME, 1.35, .4, mapOf(Part.AUDIO to 62)), Activity("13:00", "13:30", BROWSER, .5, 2.0), Activity("15:10", "15:50", PHOTOS, .7, 1.0),
	Activity("16:30", "18:00", MUSIC, .06, .9, mapOf(Part.AUDIO to 40), screen = false), Activity("20:00", "21:50", VIDEO, .5, 16.0, mapOf(Part.VIDEO to 64, Part.AUDIO to 66)),
)

const val CHAT = 10_101
const val VIDEO = 10_102
const val GAME = 10_103
const val MAPS = 10_104
const val BROWSER = 10_105
const val SHOP = 10_106
const val MUSIC = 10_107
const val MAIL = 10_108
const val PHOTOS = 10_109

/** Nothing has been recorded. */
val EMPTY = History(emptyList(), Part.entries.associateWith { emptyList() }, emptyList(), emptyList(), emptyList(), emptyList(), 0)

/** The history of a phone in the last [days] days until today at 21:40, calculated from a simple model of its power and temperature. */
fun sample(days: Int = 9): History {
	val random = Random(1)
	val zone = ZoneId.systemDefault()
	val today = LocalDate.now()
	val points = ArrayList<Point>()
	val work = ArrayList<Work>()
	val parts = Part.entries.associateWith { ArrayList<Period>() }
	val foreground = ArrayList<Foreground>()
	val breaks = ArrayList<Period>()
	val fulls = ArrayList<Full>()
	var charge = CAPACITY * .62
	var temperature = 29.0
	var charging = false
	var end = 0L
	fun add(part: Part, minute: Period) = parts.getValue(part).run { if (lastOrNull()?.end == minute.start) set(lastIndex, Period(last().start, minute.end)) else add(minute) }

	for (back in days downTo 0) {
		val day = today.minusDays(back.toLong())
		val midnight = day.atStartOfDay(zone).toInstant().toEpochMilli()
		val activities = if (back % 7 in 3..4) WEEKEND else WEEKDAY
		// charged in the evening, on some days also at noon
		val charges = if (back % 2 == 0) listOf("22:35".minute to 100) else listOf("06:50".minute to 80, "22:50".minute to 98)
		var target = 0
		var cpu = HashMap<Int, Long>()
		var data = HashMap<Int, Long>()
		for (minute in 0..<24 * 60) {
			val now = midnight + minute * MINUTE
			val span = Period(now, now + MINUTE)
			if (back == 0 && minute == "21:40".minute) break
			if (back == 5 && minute in 180..<405) {
				// switched off
				if (minute == 180) breaks += Period(points.last().time, midnight + 405 * MINUTE)
				temperature += (24 - temperature) * .02
				continue
			}
			charges.find { it.first == minute }?.let {
				charging = true
				target = it.second
			}
			val activity = activities.find { minute in it.minutes }
			val sync = minute % 45 == 0
			val load = HashMap<Int, Double>()
			if (activity != null) load[activity.uid] = activity.cpu * random.nextDouble(.8, 1.2)
			load[SYSTEM] = if (activity?.screen == true) .28 else if (sync) .2 else .012
			load[0] = if (activity?.screen == true) .17 else if (sync) .1 else .01
			if (sync) load[random.nextInt(CHAT, PHOTOS + 1)] = .3
			for ((uid, use) in load) cpu.merge(uid, (use * MINUTE).toLong(), Long::plus)
			if (activity != null) {
				data.merge(activity.uid, (activity.data * 1e6).toLong(), Long::plus)
				for ((part, minutes) in activity.parts) if (minute < activity.minutes.first + minutes) add(part, span)
				if (activity.screen) {
					add(Part.SCREEN, span)
					foreground.lastOrNull()?.takeIf { it.uid == activity.uid && it.period.end == now }?.let { foreground[foreground.lastIndex] = Foreground(it.uid, Period(it.period.start, now + MINUTE)) }
						?: foreground.add(Foreground(activity.uid, span))
				}
			}
			if (activity != null || sync || minute % 9 == 0) add(Part.AWAKE, span)
			val power = .1 + load.values.sum() * 1.05 + (if (activity?.screen == true) .75 else 0.0) + (activity?.data ?: 0.0) * .02
			val level = (charge / CAPACITY * 100)
			if (charging && level >= target) {
				charging = false
				if (target == 100) fulls += Full(now, (CAPACITY + random.nextInt(-60, 60)).roundToInt())
			}
			val input = if (charging) (if (level < 55) 23.0 else if (level < 80) 14.0 else 7.0) else 0.0
			charge = (charge + (if (charging) input else -power) / 3.9 * 1000 / 60).coerceIn(150.0, CAPACITY)
			temperature += (power * 1.05 + input * .16) * .22 - (temperature - 26.5) * .028
			if (minute % 3 == 0) points += Point(now, (charge / CAPACITY * 100).roundToInt(), (temperature * 10).roundToInt(), (3500 + 960 * charge / CAPACITY).roundToInt(), charge.roundToInt(), charging)
			if (minute % 10 == 9) {
				val period = Period(now - 9 * MINUTE, now + MINUTE)
				work += Work(period, cpu = cpu)
				if (data.isNotEmpty()) work += Work(period, data = data)
				cpu = HashMap()
				data = HashMap()
			}
			end = now + MINUTE
		}
	}
	return History(points, parts, foreground, work, breaks, fulls, end)
}
