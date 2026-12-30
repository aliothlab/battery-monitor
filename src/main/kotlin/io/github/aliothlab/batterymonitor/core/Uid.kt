// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.core

/** UserHandle.PER_USER_RANGE */
const val PER_USER = 100_000

/** Reads the output of UserHandle.formatUid(): `1000`, `u0a130`, `u10s1000` or `u0i5`. Null if it is something else. */
fun uid(text: String): Int? {
	text.toIntOrNull()?.let { return it }
	val (user, kind, id) = (UID.matchEntire(text) ?: return null).destructured
	return user.toInt() * PER_USER + id.toInt() + when (kind) {
		"a" -> FIRST_APP
		"i" -> FIRST_ISOLATED
		else -> 0
	}
}

private const val FIRST_APP = 10_000
private const val FIRST_ISOLATED = 99_000
private val UID = Regex("""u(\d+)([asi])(\d+)""")
