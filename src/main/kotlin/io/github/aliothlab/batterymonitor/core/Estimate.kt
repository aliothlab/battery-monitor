// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.core

/** What the [apps] have used, and the share of the energy that the phone itself has used in [standby], in percent. */
class Energy(val apps: Map<Int, AppUse>, val standby: Double)

/**
 * Divides the charge that the battery has lost among the apps.
 *
 * The system measures the charge, but not what has used it. It is assumed to be the sum of a constant current of the phone,
 * and of currents that are proportional to the CPU time, the time with the screen on and the transferred data of all apps.
 * These factors are different for each phone. They are determined from the whole [history] with the method of least squares.
 *
 * In each [STEP], the factors are scaled so that the sum is the charge that the battery has actually lost. While the phone
 * is connected to a charger, its use is not measured and the factors remain unchanged.
 *
 * While the screen is on, the constant current is assigned to the app in the foreground. The rest is the standby.
 */
class Estimate(val history: History) {
	/** What an app has used: hours of CPU time, hours in the foreground with the screen on, and GB. */
	private class Load(var cpu: Double = 0.0, var foreground: Double = 0.0, var data: Double = 0.0)

	/** The use of all apps in [period]. [charge] in mAh was lost by the battery in the hours [battery]. [screen] is in hours. */
	private class Step(val period: Period, val screen: Double, val battery: Double, val charge: Double) {
		val apps = HashMap<Int, Load>()
		var scale = 1.0

		fun load(uid: Int) = apps.getOrPut(uid, ::Load)
	}

	private val start = history.period?.start ?: 0
	private val steps = List(((history.end - start + STEP - 1) / STEP).toInt()) { i ->
		val period = Period(start + i * STEP, minOf(start + (i + 1) * STEP, history.end))
		val flow = history.flow(period, false)
		Step(period, history.parts.getValue(Part.SCREEN).time(period) / HOUR, flow.time / HOUR, flow.charge)
	}

	/** The steps that overlap with [period], and the part of the period in each. */
	private inline fun each(period: Period, action: (Step, Period) -> Unit) {
		val first = ((period.start - start) / STEP).toInt().coerceAtLeast(0)
		for (i in first..<steps.size) {
			val step = steps[i]
			if (step.period.start >= period.end) break
			action(step, Period(maxOf(step.period.start, period.start), minOf(step.period.end, period.end)))
		}
	}

	init {
		// What was used is assumed to be spread evenly over the time of each record.
		for (work in history.work) each(work.period) { step, part ->
			val share = part.duration.toDouble() / work.period.duration
			for ((uid, time) in work.cpu) step.load(uid).cpu += time / HOUR * share
			for ((uid, bytes) in work.data) step.load(uid).data += bytes / GB * share
		}
		// The app in the foreground remains there while the screen is off.
		val screen = history.parts.getValue(Part.SCREEN)
		for (app in history.foreground) each(app.period) { step, part ->
			val time = screen.time(part)
			if (time > 0) step.load(app.uid).foreground += time / HOUR
		}
	}

	/** In mAh per hour or GB: the constant current, CPU, screen and data. */
	private val factors = run {
		// The records of the CPU can be longer than one step.
		val rows = steps.chunked(4).filter { hour -> hour.sumOf { it.battery } > .5 }
		fun List<Step>.sum(value: (Load) -> Double) = sumOf { step -> step.apps.values.sumOf(value) * step.share }
		fit(
			rows.map { hour -> doubleArrayOf(hour.sumOf { it.battery }, hour.sum(Load::cpu), hour.sumOf { it.screen * it.share }, hour.sum(Load::data)) },
			rows.map { hour -> hour.sumOf { it.charge } },
		)
	}

	/** The part of the step in which the phone was not connected to a charger. */
	private val Step.share get() = battery / (period.duration / HOUR)

	private fun charge(load: Load) = load.cpu * factors[1] + load.foreground * (factors[0] + factors[2]) + load.data * factors[3]

	private fun standby(step: Step) = (step.period.duration / HOUR - step.screen).coerceAtLeast(0.0) * factors[0]

	init {
		for (step in steps) if (step.share > .5) {
			val sum = step.apps.values.sumOf(::charge) + standby(step)
			if (sum > 0) step.scale = step.charge.coerceAtLeast(0.0) / (sum * step.share)
		}
	}

	/** Average power in W while the phone was not connected to a charger. */
	val usual = history.period?.let { history.power(it, false) }

	fun energy(period: Period): Energy {
		class Sum(val load: Load = Load(), var charge: Double = 0.0)
		val apps = HashMap<Int, Sum>()
		var standby = 0.0
		each(period) { step, part ->
			val share = part.duration.toDouble() / step.period.duration
			for ((uid, load) in step.apps) apps.getOrPut(uid, ::Sum).run {
				this.load.cpu += load.cpu * share
				this.load.foreground += load.foreground * share
				this.load.data += load.data * share
				charge += charge(load) * share * step.scale
			}
			standby += standby(step) * share * step.scale
		}
		val sum = standby + apps.values.sumOf { it.charge }
		fun percent(charge: Double) = if (sum > 0) charge / sum * 100 else 0.0
		return Energy(
			apps.mapValues { (uid, all) -> AppUse(uid, percent(all.charge), (all.load.cpu * HOUR).toLong(), (all.load.data * GB).toLong(), (all.load.foreground * HOUR).toLong()) },
			percent(standby),
		)
	}

	private companion object {
		const val STEP = 15 * MINUTE
		const val GB = 1e9
	}
}

/**
 * Finds the factors x ≥ 0 that minimize the sum of the squares of a · x - b for all [rows] a and [values] b, by minimizing
 * it for one factor after the other.
 */
fun fit(rows: List<DoubleArray>, values: List<Double>): DoubleArray {
	val size = rows.firstOrNull()?.size ?: 4
	val products = Array(size) { i -> DoubleArray(size) { j -> rows.sumOf { it[i] * it[j] } } }
	val target = DoubleArray(size) { i -> rows.indices.sumOf { rows[it][i] * values[it] } }
	val factors = DoubleArray(size)
	repeat(1000) {
		for (i in factors.indices) if (products[i][i] > 0) {
			val others = factors.indices.sumOf { j -> if (j == i) 0.0 else products[i][j] * factors[j] }
			factors[i] = ((target[i] - others) / products[i][i]).coerceAtLeast(0.0)
		}
	}
	return factors
}

/** In milliseconds. */
const val HOUR = 3_600_000.0
