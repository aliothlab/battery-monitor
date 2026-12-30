// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.core

/**
 * Current temperatures in degrees Celsius. The system reduces the performance when the skin temperature reaches [limit].
 * Null if the phone does not report them.
 */
data class Temperatures(val skin: Float?, val cpu: Float?, val limit: Float?) {
	companion object {
		/** Reads the output of `dumpsys thermalservice`. Of several sensors with the same type, the hottest is used. */
		fun parse(lines: Sequence<String>): Temperatures {
			// The section before contains cached values.
			val current = lines.dropWhile { it != "Current temperatures from HAL:" }.toList()
			val sensors = current.drop(1).map { SENSOR.matchEntire(it.trim()) }.takeWhile { it != null }.filterNotNull()
				.groupBy({ it.groupValues[2].toInt() }, { it.groupValues[1].toFloat() }).mapValues { (_, all) -> all.filter { it > 0 }.maxOrNull() }
			val limits = current.mapNotNull { line -> THRESHOLD.matchEntire(line.trim())?.groupValues?.get(1)?.toFloat()?.takeIf { it > 0 } }
			return Temperatures(sensors[SKIN], sensors[CPU], limits.minOrNull())
		}

		private val SENSOR = Regex("""Temperature\{mValue=(-?[\d.]+), mType=(-?\d+), .*""")

		/** The second value is for THROTTLING_LIGHT, which is the first level at which the system reduces the performance. */
		private val THRESHOLD = Regex("""TemperatureThreshold\{mType=3, .*mHotThrottlingThresholds=\[[^,]+, ([\d.]+), .*""")

		// Temperature.TYPE_CPU and TYPE_SKIN
		private const val CPU = 0
		private const val SKIN = 3
	}
}
