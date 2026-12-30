// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SummaryTest {
	private fun history(temperatures: List<Int>, charge: (Int) -> Int = { 0 }, plugged: (Int) -> Boolean = { false }, fulls: List<Full> = emptyList()) = History(
		temperatures.mapIndexed { i, it -> Point(i * MINUTE, 50, it, 4000, charge(i), plugged(i)) },
		Part.entries.associateWith { emptyList() }, emptyList(), emptyList(), emptyList(), fulls, temperatures.size * MINUTE,
	)

	/** Values that change by 5 per minute between [corners]. */
	private fun course(vararg corners: Int) = corners.toList().zipWithNext { a, b -> if (a == b) List(60) { a } else (if (a < b) a..<b step 5 else a downTo b + 1 step 5).toList() }.flatten() + corners.last()

	private fun History.peaks() = peaks(period!!, 3)

	@Test
	fun `small changes are no peak`() = assertEquals(emptyList<Peak>(), history(course(250, 250, 290, 250, 250)).peaks())

	@Test
	fun `a peak starts with the rise and ends 2 degrees below`() {
		val values = course(250, 250, 400, 250, 250)
		val peak = history(values).peaks().single()
		assertEquals(400, peak.temperature)
		// The first value after the constant temperature is at most 0.5 °C higher.
		assertEquals(255, values[(peak.period.start / MINUTE).toInt()])
		assertEquals(375, values[(peak.period.end / MINUTE).toInt()])
	}

	@Test
	fun `peaks are separate and sorted by temperature`() {
		val peaks = history(course(250, 250, 350, 250, 250, 420, 300, 380, 250, 250, 250)).peaks()
		assertEquals(listOf(420, 380, 350), peaks.map { it.temperature })
		for (a in peaks) for (b in peaks) if (a !== b) assertEquals(0, a.period.overlap(b.period))
	}

	@Test
	fun `the power is measured by the charge counter`() {
		// 10 mAh per minute at 4 V
		val history = history(List(61) { 250 }, { 5000 - 10 * it })
		assertEquals(2.4, history.power(Period(0, 60 * MINUTE), false)!!, 1e-9)
		assertEquals(2.4, history.power(Period(30_000, 30 * MINUTE + 30_000), false)!!, 1e-9)
		assertNull(history.power(Period(0, 60 * MINUTE), true))
		// too little
		assertNull(history.power(Period(0, 2 * MINUTE), false))
	}

	@Test
	fun `charging is not counted as use`() {
		val history = history(List(121) { 250 }, { if (it < 60) 5000 - 10 * it else 4400 + 20 * (it - 60) }, { it >= 60 })
		assertEquals(2.4, history.power(history.period!!, false)!!, .01)
		assertEquals(4.8, history.power(history.period, true)!!, .01)
		assertEquals(61 * MINUTE, history.plugged(history.period).single().duration)
	}

	@Test
	fun `the full charge is the median`() {
		fun full(vararg charges: Int) = history(listOf(250), fulls = charges.map { Full(0, it) }).fullCharge
		assertNull(full())
		assertEquals(4900, full(4900))
		assertEquals(4880, full(4930, 4300, 4880))
	}

	@Test
	fun `the time in a period`() {
		val periods = listOf(Period(0, 10), Period(20, 30), Period(40, 50))
		assertEquals(listOf(30L, 10L, 0L, 0L), listOf(Period(0, 50), Period(5, 25), Period(10, 20), Period(60, 70)).map { periods.time(it) })
	}
}
