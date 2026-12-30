// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.ui

import android.content.Context
import android.icu.text.DisplayContext
import android.icu.text.RelativeDateTimeFormatter
import android.icu.util.ULocale
import android.text.format.DateUtils
import io.github.aliothlab.batterymonitor.R
import io.github.aliothlab.batterymonitor.core.MINUTE
import io.github.aliothlab.batterymonitor.core.Period
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToLong

private val Context.locale: Locale get() = resources.configuration.locales[0]

fun Context.number(value: Double, decimals: Int): String = String.format(locale, "%.${decimals}f", value)

/** Does not allow a line break between a value and its unit. */
private const val SPACE = "\u00a0"

/** [tenths] of a degree Celsius. */
fun Context.degrees(tenths: Int) = degrees(tenths / 10f)

fun Context.degrees(value: Float) = "${number(value.toDouble(), 1)}$SPACE℃"

fun Context.wholeDegrees(value: Float) = "${number(value.toDouble(), 0)}$SPACE℃"

fun Context.watts(value: Double) = "${number(value, if (value < 10) 1 else 0)}${SPACE}W"

fun Context.amperes(value: Double) = if (value < 1) "${number(value * 1000, 0)}${SPACE}mA" else "${number(value, 2)}${SPACE}A"

fun Context.volts(value: Double) = "${number(value, 2)}${SPACE}V"

fun Context.charge(value: Int) = "${NumberFormat.getIntegerInstance(locale).format(value)}${SPACE}mAh"

fun Context.percent(value: Double) = "${number(value, 0)}%"

fun Context.share(percent: Double) = if (percent < .05) "< ${number(.1, 1)}%" else "${number(percent, if (percent < 9.95) 1 else 0)}%"

/** In hours and minutes, or in seconds if it is shorter. */
fun Context.duration(milliseconds: Long): String {
	val seconds = (milliseconds / 1e3).roundToLong()
	if (seconds < 60) return getString(R.string.seconds, seconds)
	val total = (milliseconds.toDouble() / MINUTE).roundToLong()
	val hours = total / 60
	val minutes = total % 60
	return when {
		hours == 0L -> getString(R.string.minutes, minutes)
		minutes == 0L -> getString(R.string.hours, hours)
		else -> getString(R.string.hours_minutes, hours, minutes)
	}
}

fun date(time: Long): LocalDate = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDate()

/** For example "Today" or "Dec 24". It is capitalized for the given [position] in a sentence. */
private fun Context.day(time: Long, position: DisplayContext): String {
	val format = RelativeDateTimeFormatter.getInstance(ULocale.forLocale(locale), null, RelativeDateTimeFormatter.Style.LONG, position)
	return when (date(time)) {
		LocalDate.now() -> format.format(RelativeDateTimeFormatter.Direction.THIS, RelativeDateTimeFormatter.AbsoluteUnit.DAY)
		LocalDate.now().minusDays(1) -> format.format(RelativeDateTimeFormatter.Direction.LAST, RelativeDateTimeFormatter.AbsoluteUnit.DAY)
		else -> DateUtils.formatDateTime(this, time, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_ALL or DateUtils.FORMAT_NO_YEAR)
	}
}

fun Context.time(time: Long): String = DateUtils.formatDateTime(this, time, DateUtils.FORMAT_SHOW_TIME)

/** The days are only included if there are two. */
fun Context.times(period: Period): String {
	val days = if (period.days == 1) 0 else DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_ALL or DateUtils.FORMAT_NO_YEAR
	return DateUtils.formatDateRange(this, period.start, period.end, DateUtils.FORMAT_SHOW_TIME or days)
}

/** Number of calendar days, up to 2. */
val Period.days get() = if (date(start) == date(end)) 1 else 2

/** For example "Today 16:48 – 18:24". */
fun Context.dayAndTimes(period: Period) = if (period.days == 1) "${day(period.start, DisplayContext.CAPITALIZATION_FOR_BEGINNING_OF_SENTENCE)} ${times(period)}" else times(period)

/** For example "Today 16:48". */
fun Context.titleTime(time: Long) = "${day(time, DisplayContext.CAPITALIZATION_FOR_BEGINNING_OF_SENTENCE)} ${time(time)}"

/** For example "today 16:48". */
fun Context.dayAndTime(time: Long) = "${day(time, DisplayContext.CAPITALIZATION_FOR_MIDDLE_OF_SENTENCE)} ${time(time)}"

/** A label for the time axis of [period]. */
fun Context.axis(time: Long, period: Period) = if (period.duration <= 2 * 24 * 60 * MINUTE) time(time) else shortDate(time)

/** For example "12/24". */
fun Context.shortDate(time: Long): String = DateUtils.formatDateTime(this, time, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_NUMERIC_DATE or DateUtils.FORMAT_NO_YEAR)
