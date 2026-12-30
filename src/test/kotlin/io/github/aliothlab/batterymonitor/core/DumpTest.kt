// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.core

import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The other outputs of dumpsys. */
class DumpTest {
	private fun temperatures(text: String) = Temperatures.parse(text.trimIndent().lineSequence())

	@Test
	fun `the hottest current sensor of each type is used`() = assertEquals(
		Temperatures(36.5f, 58f, 39f),
		temperatures(
			"""
			Cached temperatures:
				Temperature{mValue=99.0, mType=3, mName=skin, mStatus=0}
			Current temperatures from HAL:
				Temperature{mValue=36.5, mType=3, mName=skin, mStatus=0}
				Temperature{mValue=0.0, mType=0, mName=cpu0, mStatus=0}
				Temperature{mValue=58.0, mType=0, mName=cpu1, mStatus=0}
				Temperature{mValue=51.0, mType=0, mName=cpu2, mStatus=0}
				Temperature{mValue=-3.0, mType=-1, mName=other, mStatus=0}
			Current cooling devices from HAL:
			Temperature static thresholds from HAL:
				TemperatureThreshold{mType=3, mName=a, mHotThrottlingThresholds=[NaN, NaN, 45.0, NaN, NaN, NaN, NaN], mColdThrottlingThresholds=[NaN]}
				TemperatureThreshold{mType=3, mName=b, mHotThrottlingThresholds=[NaN, 41.0, 45.0, NaN, NaN, NaN, NaN], mColdThrottlingThresholds=[NaN]}
				TemperatureThreshold{mType=3, mName=skin, mHotThrottlingThresholds=[NaN, 39.0, 45.0, NaN, NaN, NaN, NaN], mColdThrottlingThresholds=[NaN]}
				TemperatureThreshold{mType=3, mName=c, mHotThrottlingThresholds=[NaN, 0.0, 45.0, NaN, NaN, NaN, NaN], mColdThrottlingThresholds=[NaN]}
				TemperatureThreshold{mType=0, mName=cpu, mHotThrottlingThresholds=[NaN, 20.0, 45.0, NaN, NaN, NaN, NaN], mColdThrottlingThresholds=[NaN]}
			""",
		),
	)

	@Test
	fun `phones without sensors`() = assertEquals(Temperatures(null, null, null), temperatures("Current temperatures from HAL:\nCurrent cooling devices from HAL:"))

	private val statistics = Statistics.parse(
		"""
		|Battery History:
		|Statistics since last charge:
		|  Estimated battery capacity: 5000 mAh
		|  Last learned battery capacity: 4900 mAh
		|  Start clock time: 2026-12-24-07-02-11
		|  1000:
		|    Wake lock *alarm*: 1m partial
		|    Proc surfaceflinger:
		|      CPU: 9s 570ms usr + 13s 910ms krn ; 0ms fg
		|      1 starts
		|    Proc system:
		|      CPU: 1h 2m 3s usr + 0ms krn ; 5s fg
		|    Proc idle:
		|      CPU: 0ms usr + 0ms krn ; 0ms fg
		|  0:
		|    Proc kworker/2:1H-kblockd:
		|      CPU: 0ms usr + 1s 0ms krn ; 0ms fg
		|    Proc kworker/u32:4:
		|      CPU: 0ms usr + 2s 0ms krn ; 0ms fg
		|  u0a130:
		|    Proc com.example:
		|      CPU: 1d 0h 0m 1s 5ms usr + 0ms krn ; 0ms fg
		""".trimMargin().lineSequence(),
		ZoneOffset.UTC,
	)

	@Test
	fun `the CPU time of processes`() = assertEquals(
		mapOf(
			1000 to listOf(ProcessTime("system", 3_723_000), ProcessTime("surfaceflinger", 23_480)),
			0 to listOf(ProcessTime("kworker", 3_000)),
			10_130 to listOf(ProcessTime("com.example", 86_401_005)),
		),
		statistics.processes,
	)

	@Test
	fun `the capacity of the cell`() {
		assertEquals(Gauge(5400, 5052), Gauge.parse("design_capacity:5400000\nqmax:5052\n"))
		assertEquals(Gauge(5400, 5052), Gauge.parse("qmax:5052\ndesign_capacity:5400"))
		for (text in listOf("", "qmax:5052", "design_capacity:5400\nqmax:0", "design_capacity:5400\nqmax:")) assertNull(Gauge.parse(text))
	}

	@Test
	fun `the start and the learned capacity`() {
		assertEquals(Instant.parse("2026-12-24T07:02:11Z").toEpochMilli(), statistics.start)
		assertEquals(4900, statistics.full)
		val empty = Statistics.parse(emptySequence(), ZoneOffset.UTC)
		assertNull(empty.start)
		assertNull(empty.full)
	}
}
