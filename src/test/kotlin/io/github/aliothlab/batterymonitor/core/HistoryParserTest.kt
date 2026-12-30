// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.core

import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryParserTest {
	private val zone = ZoneId.of("Europe/Berlin")

	private fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

	/** Reads [records], of which each line is a record without the indent. */
	private fun parse(records: String, clock: String = "2026-12-30T12:00:00"): History =
		HistoryParser(at(clock), zone).parse(("Battery History [Format: 2] (1% used):\n" + records.trimIndent().lines().joinToString("\n") { "  $it" }).reader().buffered())

	private val first = "12-30 10:00:00.000 080 c0500020 status=discharging health=good plug=none temp=250 volt=4000 charge=4000"

	@Test
	fun `values are kept until they change`() {
		val history = parse(
			"""
			$first
			12-30 10:01:00.000 079 c0500020
			12-30 10:02:00.500 079 c0500020 temp=260 charge=3950
			12-30 10:03:00.000 079 c0500020 status=charging plug=ac
			""",
		)
		assertEquals(
			listOf(
				Point(at("2026-12-30T10:00:00"), 80, 250, 4000, 4000, false),
				Point(at("2026-12-30T10:01:00"), 79, 250, 4000, 4000, false),
				Point(at("2026-12-30T10:02:00") + 500, 79, 260, 4000, 3950, false),
				Point(at("2026-12-30T10:03:00"), 79, 260, 4000, 3950, true),
			),
			history.points,
		)
		assertEquals(at("2026-12-30T12:00:00"), history.end)
	}

	@Test
	fun `records without a change of the battery add no point`() =
		assertEquals(1, parse("$first\n12-30 10:01:00.000 080 80500020 +wifi_scan wake_reason=0:\"200 temp=999 wlan\"").points.size)

	@Test
	fun `quoted names can contain spaces`() {
		val history = parse("$first\n12-30 10:01:00.000 080 80500020 +job=u0a55:\"a temp=900 +screen b\" temp=270 +camera")
		assertEquals(270, history.points.last().temperature)
		assertEquals(emptyList<Period>(), history.parts[Part.SCREEN])
		assertEquals(1, history.parts.getValue(Part.CAMERA).size)
	}

	@Test
	fun `parts start and end`() {
		val history = parse(
			"""
			$first -audio
			12-30 10:01:00.000 080 80500020 +screen +running
			12-30 10:02:00.000 080 80500020 +screen
			12-30 10:03:00.000 080 80500020 -screen phone_signal_strength=poor
			12-30 10:04:00.000 080 80500020 phone_signal_strength=good
			""",
		)
		assertEquals(listOf(Period(at("2026-12-30T10:01:00"), at("2026-12-30T10:03:00"))), history.parts[Part.SCREEN])
		assertEquals(listOf(Period(at("2026-12-30T10:03:00"), at("2026-12-30T10:04:00"))), history.parts[Part.WEAK_SIGNAL])
		assertEquals(emptyList<Period>(), history.parts[Part.AUDIO])
		// still active
		assertEquals(listOf(Period(at("2026-12-30T10:01:00"), history.end)), history.parts[Part.AWAKE])
	}

	@Test
	fun `an app remains in the foreground until the next one`() {
		val history = parse(
			"""
			$first top=u0a100:"com.example.a"
			12-30 10:05:00.000 080 80500020 -top=u0a100:"com.example.a"
			12-30 10:05:00.000 080 80500020 +top=u0a101:"com.example.b"
			12-30 10:06:00.000 080 80500020 +top=u10a102:"com.example.c"
			""",
		)
		assertEquals(
			listOf(
				Foreground(10_100, Period(at("2026-12-30T10:00:00"), at("2026-12-30T10:05:00"))),
				Foreground(10_101, Period(at("2026-12-30T10:05:00"), at("2026-12-30T10:06:00"))),
				Foreground(1_010_102, Period(at("2026-12-30T10:06:00"), history.end)),
			),
			history.foreground,
		)
		assertEquals(mapOf(10_100 to "com.example.a", 10_101 to "com.example.b", 1_010_102 to "com.example.c"), history.packages)
	}

	@Test
	fun `a reset does not interrupt the history`() {
		val history = parse(
			"""
			$first +screen
			12-30 10:05:00.000 RESET:TIME: 2026-12-30-10-05-00
			12-30 10:05:00.000 079 c0500020 status=discharging plug=none temp=250 volt=3990 charge=3950 +screen
			12-30 10:06:00.000 079 80500020 -screen
			""",
		)
		assertEquals(emptyList<Period>(), history.breaks)
		assertEquals(6 * MINUTE, history.parts.getValue(Part.SCREEN).time(history.period!!))
	}

	@Test
	fun `the time while the phone was off is a break`() {
		for (off in listOf("12-30 10:05:00.000 SHUTDOWN\n", "", "12-30 10:05:00.000 SHUTDOWN\n12-30 10:20:00.000 START\n12-30 10:20:10.000 SHUTDOWN\n")) {
			val history = parse(
				"$first +screen\n12-30 10:04:00.000 078 c0500020 charge=3900\n$off" +
					"12-30 10:30:00.000 START\n12-30 10:30:00.000 TIME: 2026-12-30-10-30-00\n12-30 10:30:05.000 077 c0500020 status=discharging plug=none temp=200 volt=3990 charge=3850",
			)
			assertEquals(listOf(Period(at("2026-12-30T10:04:00"), at("2026-12-30T10:30:05"))), history.breaks)
			assertTrue(history.resumed(2))
			assertEquals(0L, history.validity(1).duration)
			assertTrue(history.parts.getValue(Part.SCREEN).single().end <= at("2026-12-30T10:30:00"))
			assertEquals(100.0, history.flow(history.period!!, false).charge, 0.0)
		}
	}

	@Test
	fun `the year is the last one that is not in the future`() {
		val history = parse("12-31 23:59:00.000 080 c0500020 plug=none temp=250 volt=4000 charge=4000\n01-01 00:01:00.000 079 c0500020 charge=3950", "2027-01-01T08:00:00")
		assertEquals(listOf(at("2026-12-31T23:59:00"), at("2027-01-01T00:01:00")), history.points.map { it.time })
	}

	@Test
	fun `a leap day is in the last leap year`() =
		assertEquals(at("2028-02-29T10:00:00"), parse("02-29 10:00:00.000 080 c0500020 plug=none temp=250 volt=4000 charge=4000", "2029-02-28T10:00:00").points.single().time)

	@Test
	fun `the time never decreases`() {
		// The hour from 2 to 3 exists twice when daylight saving time ends.
		val autumn = parse("10-25 02:50:00.000 080 c0500020 plug=none temp=250 volt=4000 charge=4000\n10-25 02:10:00.000 079 c0500020 charge=3950\n10-25 03:10:00.000 078 c0500020 charge=3900")
		assertEquals(autumn.points.map { it.time }.sorted(), autumn.points.map { it.time })
		assertEquals(at("2026-10-25T03:10:00"), autumn.points.last().time)
		// The clock was wrong until the third record.
		val wrong = parse("$first\n12-30 23:00:00.000 079 c0500020 charge=3950\n12-30 10:02:00.000 078 c0500020 charge=3900")
		assertEquals(listOf(0L, 0L, 2 * MINUTE), wrong.points.map { it.time - wrong.points.first().time })
	}

	@Test
	fun `statistics are assigned to the time before the record`() {
		val history = parse(
			"""
			$first
			12-30 10:10:00.000 080 80500020 +cpu
			                Stats: duration=60000 cpu=steps: [3243, 0] clusters: [0, 0] usage: 3252
			                   u0a130: time: [2028, 12]
			                   1000: time: [100, 50]
			                   other: time: [7, 7]
			                Stats: duration=120000 wifi=rx-pkts: 9
			                   u0a130: rx-pkts: 4 rx-B: 376 tx-pkts: 12 tx-B: 856
			                Stats: duration=120000 mobile_radio=rx-pkts: 9
			                   u0a130: rx-B: 24
			                Stats: duration=120000 screen=x
			                   u0a130: time: 77
			12-30 10:11:00.000 *OVERFLOW*
			""",
		)
		assertEquals(3, history.work.size)
		val (cpu, wifi, mobile) = history.work
		assertEquals(Period(at("2026-12-30T10:09:00"), at("2026-12-30T10:10:00")), cpu.period)
		assertEquals(mapOf(10_130 to 2040L, 1_000 to 150L), cpu.cpu)
		assertEquals(Period(at("2026-12-30T10:08:00"), at("2026-12-30T10:10:00")), wifi.period)
		assertEquals(mapOf(10_130 to 1232L), wifi.data)
		assertEquals(mapOf(10_130 to 24L), mobile.data)
	}

	@Test
	fun `the charge when the battery became full`() {
		val history = parse(
			"""
			$first
			12-30 10:10:00.000 100 c0500020 status=charging plug=ac volt=4461 charge=4900
			12-30 10:20:00.000 100 c0500020 status=full volt=4439 charge=4933
			12-30 10:30:00.000 099 c0500020 status=discharging plug=none volt=4400
			""",
		)
		assertEquals(listOf(Full(at("2026-12-30T10:20:00"), 4933)), history.fulls)
	}

	@Test
	fun `phones without a charge counter`() {
		val history = parse("12-30 10:00:00.000 080 c0500020 plug=none temp=250 volt=4000\n12-30 11:00:00.000 100 c0500020 status=full")
		assertEquals(emptyList<Full>(), history.fulls)
		assertNull(history.fullCharge)
		assertNull(history.power(history.period!!, false))
	}

	@Test
	fun `nothing has been recorded`() = assertNull(parse("").period)

	@Test
	fun `errors are not a history`() {
		for (text in listOf("", "Permission Denial: can't dump batterystats", "Can't find service: batterystats")) {
			assertThrows(IllegalArgumentException::class.java) { HistoryParser(0, zone).parse(text.reader().buffered()) }
		}
		assertThrows(IllegalArgumentException::class.java) { parse("$first\n").also { HistoryParser(at("2026-12-30T12:00:00"), zone).parse("Battery History\n  $first\n\n*** SERVICE 'batterystats' DUMP TIMEOUT (60000ms) EXPIRED ***\n".reader().buffered()) } }
	}

	@Test
	fun `the formats of a UID`() {
		assertEquals(listOf(1000, 10_130, 1_001_000, 99_005, null, null), listOf("1000", "u0a130", "u10s1000", "u0i5", "com.example", "u0x5").map(::uid))
	}
}
