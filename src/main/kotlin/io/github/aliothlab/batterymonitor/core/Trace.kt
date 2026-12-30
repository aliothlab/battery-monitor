// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.core

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.log10
import kotlin.math.pow

/** Measurements of the last [length] milliseconds. */
data class Trace(val length: Long, val values: List<Pair<Long, Float>> = emptyList()) {
	/** Adds the [value] at [time]. If it is null, the values before are forgotten. */
	fun add(time: Long, value: Float?): Trace =
		if (value == null) copy(values = emptyList()) else copy(values = values.dropWhile { it.first < time - length } + (time to value))

	/** The lines between the values. They are interrupted where nothing was measured for longer than [gap]. */
	fun lines(gap: Long): List<List<Pair<Long, Float>>> {
		val lines = ArrayList<MutableList<Pair<Long, Float>>>()
		for (value in values) if (value.first - (lines.lastOrNull()?.last()?.first ?: Long.MIN_VALUE / 2) > gap) lines += mutableListOf(value) else lines.last() += value
		return lines
	}
}

/** The range of an axis that contains 0 and all values, and ends at 1, 2 or 5 times a power of ten. */
fun axis(values: Iterable<Float>): ClosedFloatingPointRange<Float> {
	val low = values.minOrNull() ?: 0f
	val high = values.maxOrNull() ?: 0f
	return -limit(-low)..limit(if (low < 0 && high <= 0) 0f else maxOf(high, SMALLEST))
}

/** The values of [axis] to label: both ends and 0, or the middle if one of them is 0. An end that is close to 0 has no space for a label. */
fun marks(axis: ClosedFloatingPointRange<Float>): List<Float> {
	val (low, high) = axis.start to axis.endInclusive
	return if (low < 0 && high > 0) listOf(low, 0f, high).filter { it == 0f || abs(it) >= (high - low) / 6 } else listOf(low, (low + high) / 2, high)
}

private const val SMALLEST = .5f

private fun limit(value: Float): Float {
	if (value <= 0) return 0f
	val power = 10f.pow(ceil(log10(value)) - 1)
	return listOf(1f, 2f, 5f, 10f).first { it * power >= value * .999f } * power
}
