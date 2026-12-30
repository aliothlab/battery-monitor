// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.core

/** The sum of the number or list after [label] in the output of PowerStats, such as `time: [2028, 12]`. */
fun String.sum(label: String): Long {
	var i = indexOf(label)
	if (i < 0) return 0
	i += label.length
	val list = i < length && this[i] == '['
	var sum = 0L
	var value = 0L
	while (i < length) {
		val c = this[i++]
		if (c.isDigit()) value = value * 10 + (c - '0')
		else {
			sum += value
			value = 0
			if (!list || c == ']') break
		}
	}
	return sum + value
}
