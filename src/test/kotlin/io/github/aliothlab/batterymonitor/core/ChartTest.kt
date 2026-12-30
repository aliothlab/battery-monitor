// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.core

import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartTest {
	private val zone = ZoneId.of("Europe/Berlin")

	private fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

	private fun history(values: List<Int>, breaks: List<Period> = emptyList()) = History(
		values.mapIndexed { i, it -> Point(i * 1000L, it, it, 4000, 0, false) }, Part.entries.associateWith { emptyList() }, emptyList(),
		listOf(Work(Period(0, 100_000), cpu = mapOf(1 to 1000L))), breaks, emptyList(), values.size * 1000L,
	)

	@Test
	fun `slots start on the local hour`() {
		val slots = slots(Period(at("2026-12-30T10:20:00"), at("2026-12-30T12:10:00")), Duration.ofHours(1), zone)
		assertEquals(listOf(40L, 60L, 10L), slots.map { it.duration / MINUTE })
		assertEquals(at("2026-12-30T11:00:00"), slots[1].start)
	}

	@Test
	fun `days with a change of the clock`() {
		val step = Duration.ofDays(1)
		assertEquals(listOf(23L), slots(Period(at("2026-03-29T00:00:00"), at("2026-03-30T00:00:00")), step, zone).map { it.duration / 60 / MINUTE })
		assertEquals(listOf(25L), slots(Period(at("2026-10-25T00:00:00"), at("2026-10-26T00:00:00")), step, zone).map { it.duration / 60 / MINUTE })
		for (day in listOf("2026-03-29", "2026-10-25")) {
			val period = Period(at("${day}T00:00:00"), at("${day}T12:00:00"))
			val slots = slots(period, Duration.ofHours(1), zone)
			assertEquals(period.duration, slots.sumOf { it.duration })
			assertTrue(slots.all { it.duration > 0 })
		}
	}

	@Test
	fun `a short history is displayed completely`() {
		val hour = 60 * MINUTE
		assertEquals(Period(0, 5 * hour), Range.DAY.of(Period(0, 5 * hour)))
		assertEquals(Period(6 * hour, 30 * hour), Range.DAY.of(Period(0, 30 * hour)))
		assertEquals(Period(0, 300 * hour), Range.ALL.of(Period(0, 300 * hour)))
	}

	@Test
	fun `the scale of the temperature`() {
		assertEquals(200..400, temperatureRange(emptyList()))
		assertEquals(200..400, temperatureRange(listOf(250, 400)))
		assertEquals(-100..500, temperatureRange(listOf(-15, 401)))
	}

	@Test
	fun `the highest and lowest values are kept`() {
		val values = List(10_000) { 300 + it % 3 }.toMutableList().apply {
			this[4321] = 450
			this[8765] = 100
		}
		val line = history(values).lines(Period(0, 10_000_000), 100, Point::temperature).single()
		assertTrue(line.size <= 500)
		assertTrue(4_321_000L to 450 in line && 8_765_000L to 100 in line)
	}

	@Test
	fun `lines are interrupted while the phone is off`() {
		val lines = history(List(10) { 300 }, listOf(Period(4000, 5000))).lines(Period(0, 10_000), 1000, Point::temperature)
		assertEquals(listOf(0L to 4000L, 5000L to 10_000L), lines.map { it.first().first to it.last().first })
	}

	@Test
	fun `the CPU time in parts of a period`() =
		assertEquals(listOf(100L, 100L, 100L, 100L), history(List(100) { 300 }).cpu(1, Period(10_000, 50_000), 4))
}
