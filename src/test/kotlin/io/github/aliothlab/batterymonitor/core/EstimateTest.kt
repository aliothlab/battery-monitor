// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val QUARTER = 15 * MINUTE

/** In mAh per hour or GB. */
private const val BASE = 20.0
private const val CPU = 300.0
private const val SCREEN = 200.0
private const val DATA = 100.0

class EstimateTest {
	/** What happens in a quarter of an hour: hours of CPU time, GB, and whether the screen is on. */
	private class Quarter(val cpu: Map<Int, Double> = emptyMap(), val data: Double = 0.0, val screen: Boolean = false, val app: Int = 1, val plugged: Boolean = false)

	/** A phone that uses exactly the above factors. */
	private fun phone(quarters: List<Quarter>): History {
		var charge = 1e6
		val points = ArrayList<Point>()
		val work = ArrayList<Work>()
		quarters.forEachIndexed { i, now ->
			val period = Period(i * QUARTER, (i + 1) * QUARTER)
			points += Point(period.start, 50, 250, 4000, charge.toInt(), now.plugged)
			work += Work(period, cpu = now.cpu.mapValues { (it.value * HOUR).toLong() })
			if (now.data > 0) work += Work(period, data = mapOf(now.app to (now.data * 1e9).toLong()))
			charge += if (now.plugged) 5000.0 else -(BASE / 4 + CPU * now.cpu.values.sum() + (if (now.screen) SCREEN / 4 else 0.0) + DATA * now.data)
		}
		val end = quarters.size * QUARTER
		points += Point(end, 50, 250, 4000, charge.toInt(), false)
		fun periods(test: (Quarter) -> Boolean) = quarters.mapIndexedNotNull { i, it -> if (test(it)) Period(i * QUARTER, (i + 1) * QUARTER) else null }
		return History(
			points, Part.entries.associateWith { part -> if (part == Part.SCREEN) periods { it.screen } else emptyList() },
			quarters.mapIndexed { i, it -> Foreground(it.app, Period(i * QUARTER, (i + 1) * QUARTER)) }, work, emptyList(), emptyList(), end,
		)
	}

	private val varied = List(400) {
		Quarter(mapOf(1 to it % 7 * .4, 2 to it % 5 * .3), data = it / 4 % 3 * 2.0, screen = it / 4 % 4 == 0)
	}

	@Test
	fun `the factors of the phone are found`() {
		val estimate = Estimate(phone(varied + Quarter(mapOf(1 to 1.0, 2 to 3.0), 1.0, true)))
		val last = Period(400 * QUARTER, 401 * QUARTER)
		val energy = estimate.energy(last)
		val sum = BASE / 4 + SCREEN / 4 + 4 * CPU + DATA
		assertEquals((BASE / 4 + SCREEN / 4 + CPU + DATA) / sum * 100, energy.apps.getValue(1).share, .5)
		assertEquals(3 * CPU / sum * 100, energy.apps.getValue(2).share, .5)
		assertEquals(0.0, energy.standby, 0.0)
	}

	@Test
	fun `the shares add up to 100 percent`() {
		val estimate = Estimate(phone(varied))
		for (period in listOf(Period(0, 400 * QUARTER), Period(7 * MINUTE, 95 * MINUTE), Period(100 * QUARTER, 101 * QUARTER))) {
			val energy = estimate.energy(period)
			assertEquals(100.0, energy.standby + energy.apps.values.sumOf { it.share }, 1e-6)
		}
	}

	@Test
	fun `standby is what the phone uses with the screen off`() {
		val energy = Estimate(phone(varied + List(8) { Quarter() })).energy(Period(400 * QUARTER, 408 * QUARTER))
		assertEquals(100.0, energy.standby, 1e-6)
		assertEquals(0L, energy.apps[1]?.foreground ?: 0)
	}

	@Test
	fun `charging does not change the shares`() {
		val apps = mapOf(1 to 1.0, 2 to 3.0)
		val estimate = Estimate(phone(varied + Quarter(apps) + List(8) { Quarter(apps, plugged = true) }))
		val used = estimate.energy(Period(400 * QUARTER, 401 * QUARTER))
		val charging = estimate.energy(Period(402 * QUARTER, 408 * QUARTER))
		for (uid in 1..2) assertEquals(used.apps.getValue(uid).share, charging.apps.getValue(uid).share, .5)
	}

	@Test
	fun `long statistics are spread evenly`() {
		val history = phone(varied)
		val long = Work(Period(0, 40 * QUARTER), cpu = mapOf(9 to 40_000L))
		val apps = Estimate(History(history.points, history.parts, history.foreground, history.work + long, emptyList(), emptyList(), history.end)).energy(Period(10 * QUARTER, 20 * QUARTER)).apps
		assertEquals(10_000.0, apps.getValue(9).cpu.toDouble(), 20.0)
	}

	@Test
	fun `combined apps have the sum of their use`() {
		val history = phone(varied)
		val period = Period(3 * QUARTER, 50 * QUARTER)
		val (one, two) = Estimate(history).energy(period).apps.run { getValue(1) to getValue(2) }
		val both = Estimate(history.combine(mapOf(1 to 2))).energy(period).apps
		assertEquals(setOf(2), both.keys)
		assertEquals(one.share + two.share, both.getValue(2).share, 1e-6)
		assertEquals((one.cpu + two.cpu).toDouble(), both.getValue(2).cpu.toDouble(), 2.0)
		assertEquals((one.foreground + two.foreground).toDouble(), both.getValue(2).foreground.toDouble(), 2.0)
	}

	@Test
	fun `a history without use`() {
		val history = History(listOf(Point(0, 50, 250, 4000, 0, false)), Part.entries.associateWith { emptyList() }, emptyList(), emptyList(), emptyList(), emptyList(), QUARTER)
		val energy = Estimate(history).energy(Period(0, QUARTER))
		assertEquals(0.0, energy.standby, 0.0)
		assertTrue(energy.apps.isEmpty())
	}

	@Test
	fun `factors are never negative`() {
		// Without the limit, the solution would be (2, -1).
		val rows = listOf(doubleArrayOf(1.0, 0.0), doubleArrayOf(0.0, 1.0), doubleArrayOf(1.0, 1.0))
		assertArrayEquals(doubleArrayOf(1.5, 0.0), fit(rows, listOf(2.0, -1.0, 1.0)), 1e-9)
		assertArrayEquals(doubleArrayOf(2.0, 3.0), fit(rows, listOf(2.0, 3.0, 5.0)), 1e-9)
	}
}
