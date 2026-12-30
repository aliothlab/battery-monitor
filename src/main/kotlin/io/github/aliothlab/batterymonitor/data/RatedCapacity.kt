// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.data

/** Reads the capacity of the battery in mAh from the output of `dumpsys batterystats --power-profile`, or null if it is missing or a placeholder. */
fun ratedCapacity(profile: Sequence<String>): Int? = profile.firstNotNullOfOrNull { line -> line.substringAfter(CAPACITY, "").trim().toDoubleOrNull()?.toInt() }?.takeIf { it != PLACEHOLDER }

private const val CAPACITY = " battery.capacity="

/** The value in the power_profile.xml of Android, which manufacturers should replace. */
private const val PLACEHOLDER = 2

/**
 * The typical capacity in mAh by Build.DEVICE for phones whose system does not contain it.
 *
 * https://support.google.com/pixelphone/answer/7158570
 */
val PIXEL_CAPACITIES = mapOf(
	"oriole" to 4614, "raven" to 5003, "bluejay" to 4410,
	"panther" to 4355, "cheetah" to 5000, "lynx" to 4385, "felix" to 4821,
	"shiba" to 4575, "husky" to 5050, "akita" to 4492,
	"tokay" to 4700, "caiman" to 4700, "komodo" to 5060, "comet" to 4650, "tegu" to 5100,
	"frankel" to 4970, "blazer" to 4870, "mustang" to 5200, "rango" to 5015, "stallion" to 5100,
	"cubs" to 4985, "grizzly" to 4850, "kodiak" to 5115, "yogi" to 4806,
)
