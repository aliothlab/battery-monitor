// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.core

import kotlin.math.abs
import kotlin.math.sign

/**
 * Finds out which sign a current into the battery has. Android defines it as positive, but some phones report the opposite.
 * Without a charger, a current can only flow out of the battery. With a charger, the change of the charge shows the direction.
 *
 * [value] is 1 or -1, or 0 as long as it is unknown.
 */
class CurrentSign(value: Int) {
	var value = value
		private set
	private var plugged: Boolean? = null
	private var changed = Long.MIN_VALUE / 2

	/** The first charge with a charger, the last time, and the charge that has flowed since then according to the current. */
	private var first = 0L
	private var last = 0L
	private var flowed = 0.0

	/**
	 * Adds a measurement of the [current] in µA and the [charge] in µAh at [time]. Returns false if the current can still be
	 * the one from before the charger was connected or disconnected.
	 */
	fun add(time: Long, plugged: Boolean, current: Long, charge: Long): Boolean {
		if (plugged != this.plugged) {
			if (this.plugged != null) changed = time
			this.plugged = plugged
			first = 0
		}
		if (time - changed < DELAY) return false
		if (!plugged) {
			if (current != 0L) value = -current.sign
		} else if (value == 0 && charge > 0) {
			if (first == 0L) {
				first = charge
				flowed = 0.0
			} else flowed += current * (time - last) / HOUR
			last = time
			if (abs(charge - first) >= CLEAR && flowed != 0.0) value = (charge - first).sign * flowed.sign.toInt()
		}
		return true
	}

	private companion object {
		/** Fuel gauges measure about once per second. */
		const val DELAY = 2_000L
		const val HOUR = 3_600_000.0

		/** A change of the charge in µAh that is larger than the resolution of the fuel gauge. */
		const val CLEAR = 5_000L
	}
}
