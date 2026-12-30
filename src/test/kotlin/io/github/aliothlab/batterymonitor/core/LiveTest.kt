// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What is measured now. */
class LiveTest {
	private fun load(text: String, cpus: Int = 8) = CpuLoad.parse(text.trimIndent().lineSequence(), cpus)

	@Test
	fun `the load of processes is related to all CPUs`() = assertEquals(
		CpuLoad(5_002, 22.0, mapOf("system_server" to 12.5, "com.example.a:remote" to 1.0, "kworker" to .75, "name with: colon" to .05, "example" to 0.0)),
		load(
			"""
			Load: 5.34 / 2.89 / 1.15
			CPU usage from 5012ms to 10ms ago (2026-12-30 11:31:47.653 to 2026-12-30 11:31:52.655) with 99% awake:
			  100% 692/system_server: 60% user + 40% kernel / faults: 27792 minor 457 major
			  8% 4711/com.example.a:remote: 5% user + 3% kernel / faults: 5 minor
			  4% 33/kworker/2:1H-kblockd: 0% user + 4% kernel
			 +2% 34/kworker/u32:4: 0% user + 2% kernel
			 -0.4% 939/name with: colon: 0.4% user + 0% kernel
			 +0% 944/example: 0% user + 0% kernel
			24% TOTAL: 14% user + 7.5% kernel + 2% iowait + 0.4% irq + 0.1% softirq
			""",
		),
	)

	@Test
	fun `a total without waiting`() = assertEquals(9.5, load("CPU usage from 9ms to 1ms ago (x):\n9.5% TOTAL: 6.1% user + 3.4% kernel")!!.total, 0.0)

	@Test
	fun `nothing was measured`() {
		assertNull(load(""))
		assertNull(load("Permission Denial: can't dump cpuinfo"))
	}

	@Test
	fun `the load of apps is related to all CPUs`() = assertEquals(
		CpuLoad(5_000, 6.0, mapOf(1_000 to 4.0, 10_130 to 2.0)),
		CpuLoad.parseSample(
			"""
			cpu (1)
			  duration=5000 
			  steps: [3243, 0] clusters: [0, 0] usage: 5000
			  UID 1000: time: 1600
			  UID u0a130: time: [700, 100]
			  UID other: time: 5
			wakelock (12)
			  duration=9 
			  UID u0a131: time: 100
			""".trimIndent().lineSequence(),
			8,
		),
	)

	@Test
	fun `no load of apps was measured`() {
		for (text in listOf("", "CpuPowerStatsCollector: disabled", "cpu (1)\n  duration=0")) assertNull(CpuLoad.parseSample(text.lineSequence(), 8))
	}

	@Test
	fun `the power from the charger`() {
		assertEquals(13.66, chargerPower("1594000\n8572000\n")!!, .01)
		for (text in listOf("", "0\n0", "0\n47000", "-500000\n5000000", "444000")) assertNull(chargerPower(text))
	}

	/** Adds a measurement every second. */
	private fun CurrentSign.run(from: Int, to: Int, plugged: Boolean, current: Long, charge: (Int) -> Long = { 0 }) = (from..to).map { add(it * 1_000L, plugged, current, charge(it)) }

	@Test
	fun `without a charger the current flows out of the battery`() {
		assertEquals(1, CurrentSign(0).apply { run(0, 1, false, -300_000) }.value)
		assertEquals(-1, CurrentSign(0).apply { run(0, 1, false, 300_000) }.value)
		assertEquals(-1, CurrentSign(-1).apply { run(0, 1, false, 0) }.value)
	}

	@Test
	fun `the current from before a charger was disconnected is ignored`() {
		val sign = CurrentSign(-1)
		assertEquals(listOf(true, true), sign.run(0, 1, true, -2_900_000))
		assertEquals(listOf(false, false), sign.run(2, 3, false, -2_900_000))
		assertEquals(-1, sign.value)
		assertEquals(listOf(true), sign.run(4, 4, false, 300_000))
		assertEquals(-1, sign.value)
	}

	@Test
	fun `with a charger the charge shows the direction`() {
		// 3.6 A are 1 mAh per second.
		fun sign(current: Long, change: Int, seconds: Int) = CurrentSign(0).apply { run(0, seconds, true, current) { 2_000_000L + it * change } }.value
		assertEquals(0, sign(3_600_000, 1_000, 4))
		assertEquals(1, sign(3_600_000, 1_000, 5))
		assertEquals(-1, sign(-3_600_000, 1_000, 5))
		// The phone uses more than it receives.
		assertEquals(1, sign(-360_000, -100, 50))
		assertEquals(-1, sign(360_000, -100, 50))
		assertEquals(0, CurrentSign(0).apply { run(0, 100, true, 3_600_000) }.value)
	}

	private fun trace(vararg times: Long) = times.fold(Trace(10)) { trace, time -> trace.add(time, time.toFloat()) }

	@Test
	fun `a trace contains the last values`() {
		assertEquals(listOf(5L, 9L, 15L), trace(1, 4, 5, 9, 15).values.map { it.first })
		assertEquals(emptyList<Any>(), trace(1, 4).add(5, null).values)
	}

	@Test
	fun `a trace is interrupted where nothing was measured`() =
		assertEquals(listOf(listOf(1L, 2L, 4L), listOf(7L), listOf(10L)), trace(1, 2, 4, 7, 10).lines(2).map { line -> line.map { it.first } })

	@Test
	fun `the axis ends at a round value`() {
		for ((highest, end) in listOf(0f to .5f, .3f to .5f, .51f to 1f, 1f to 1f, 1.62f to 2f, 2.1f to 5f, 7f to 10f, 10f to 10f, 23f to 50f, 120f to 200f)) assertEquals(0f..end, axis(listOf(highest)))
		assertEquals(-2f..5f, axis(listOf(-1.2f, 3f)))
		assertEquals(-5f..0f, axis(listOf(-4.5f, -3f)))
	}

	@Test
	fun `labels do not overlap`() {
		assertEquals(listOf(0f, 2.5f, 5f), marks(0f..5f))
		assertEquals(listOf(-5f, -2.5f, 0f), marks(-5f..0f))
		assertEquals(listOf(-2f, 0f, 5f), marks(-2f..5f))
		assertEquals(listOf(0f, 20f), marks(-.5f..20f))
	}
}
