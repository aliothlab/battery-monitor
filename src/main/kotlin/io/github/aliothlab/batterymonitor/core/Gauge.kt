// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.core

/**
 * What the fuel gauge knows about the cell, in mAh: the [design] capacity, and the [cell] capacity that is left after
 * aging. The phone does not use all of it, because it stops charging and discharging early.
 */
data class Gauge(val design: Int, val cell: Int) {
	companion object {
		/** Reads lines such as `qmax:5052`. The design capacity can be in µAh. Null if a value is missing. */
		fun parse(text: String): Gauge? {
			val values = text.lines().associate { it.substringBefore(':') to it.substringAfter(':', "").trim().toIntOrNull() }
			fun read(name: String) = values[name]?.let { if (it >= MICRO) it / 1000 else it }?.takeIf { it > 0 }
			return Gauge(read(DESIGN) ?: return null, read(CELL) ?: return null)
		}

		const val DESIGN = "design_capacity"
		const val CELL = "qmax"
		private const val MICRO = 100_000
	}
}

/** Reads the current in µA and the voltage in µV between the charger and the phone, one per line, and returns the power in W. Null if nothing is received. */
fun chargerPower(text: String): Double? {
	val (current, voltage) = text.lines().mapNotNull { it.trim().toLongOrNull() }.takeIf { it.size == 2 } ?: return null
	return if (current > 0 && voltage > 0) current / 1e6 * (voltage / 1e6) else null
}
