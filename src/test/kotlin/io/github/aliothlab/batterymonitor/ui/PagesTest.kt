// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.ui

import android.net.Uri
import android.os.BatteryManager
import android.provider.Settings
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import io.github.aliothlab.batterymonitor.CHAT
import io.github.aliothlab.batterymonitor.EMPTY
import io.github.aliothlab.batterymonitor.FakeSource
import io.github.aliothlab.batterymonitor.MainActivity
import io.github.aliothlab.batterymonitor.R
import io.github.aliothlab.batterymonitor.TestApp
import io.github.aliothlab.batterymonitor.VIDEO
import io.github.aliothlab.batterymonitor.core.Full
import io.github.aliothlab.batterymonitor.core.Gauge
import io.github.aliothlab.batterymonitor.core.History
import io.github.aliothlab.batterymonitor.core.Range
import io.github.aliothlab.batterymonitor.core.Temperatures
import io.github.aliothlab.batterymonitor.core.peaks
import io.github.aliothlab.batterymonitor.core.summary
import io.github.aliothlab.batterymonitor.data.AccessState
import io.github.aliothlab.batterymonitor.data.Battery
import io.github.aliothlab.batterymonitor.sample
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37], application = TestApp::class, qualifiers = "en-rUS-w412dp-h892dp-xhdpi")
class PagesTest {
	@get:Rule
	val screen = createEmptyComposeRule()
	private val app get() = RuntimeEnvironment.getApplication() as TestApp

	private fun text(id: Int, vararg args: Any) = app.getString(id, *args)

	private fun start(setUp: FakeSource.() -> Unit = {}): ActivityScenario<MainActivity> {
		app.phone.setUp()
		return ActivityScenario.launch(MainActivity::class.java)
	}

	private fun waitFor(text: String) = screen.waitUntil(10_000) { screen.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

	/** Waits until [text] can be reached on the first page. */
	private fun reach(text: String) = screen.waitUntil(10_000) { runCatching { scrollTo(text) }.isSuccess }

	private fun scrollTo(text: String) = screen.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(text))

	private val timeline = SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions)
	private val selection get() = screen.onAllNodes(timeline).fetchSemanticsNodes().single().config.getOrNull(SemanticsProperties.StateDescription)

	private fun open(tab: Int) = screen.onNode(hasText(text(tab)) and hasClickAction()).performClick()

	/** Opens the history. */
	private fun home(setUp: FakeSource.() -> Unit = {}): ActivityScenario<MainActivity> = start(setUp).also {
		open(R.string.history)
		screen.waitUntil(10_000) { screen.onAllNodes(timeline).fetchSemanticsNodes().isNotEmpty() }
	}

	private fun act(name: Int) {
		val action = screen.onNode(timeline).fetchSemanticsNode().config[SemanticsActions.CustomActions].first { it.label == text(name) }
		check(screen.runOnIdle { action.action() })
	}

	@Test
	fun `a tap selects a part and a second one clears it`() {
		home()
		screen.onNode(timeline).performTouchInput { click(centerLeft + Offset(width / 2f, 0f)) }
		screen.waitForIdle()
		val first = selection
		checkNotNull(first)
		screen.assertHeading(first)
		screen.onNode(timeline).performTouchInput { click(centerLeft + Offset(width / 2f, 0f)) }
		screen.waitForIdle()
		check(selection == null)
	}

	@Test
	fun `a drag selects several parts`() {
		home()
		screen.onNode(timeline).performTouchInput { swipe(centerLeft + Offset(width * .2f, 0f), centerLeft + Offset(width * .6f, 0f)) }
		screen.waitForIdle()
		val several = checkNotNull(selection)
		act(R.string.a11y_next)
		screen.waitForIdle()
		check(selection != several)
	}

	@Test
	fun `the selection is cleared by the button, back, and another range`() {
		val scenario = home()
		fun select() {
			act(R.string.a11y_previous)
			screen.waitForIdle()
			checkNotNull(selection)
		}
		select()
		scrollTo(selection!!)
		screen.onNode(hasContentDescription(text(R.string.clear))).performClick()
		screen.waitForIdle()
		check(selection == null)
		select()
		scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
		screen.waitForIdle()
		check(selection == null)
		select()
		screen.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
		screen.onNode(hasText(text(R.string.range_days))).performClick()
		screen.waitForIdle()
		check(selection == null)
	}

	@Test
	fun `a warm period shows its details`() {
		home()
		val peak = screen.onAllNodes(hasText("℃", substring = true) and hasClickAction())[0]
		peak.performClick()
		screen.waitForIdle()
		peak.assertIsSelected()
		screen.assertHeading(checkNotNull(selection))
		screen.onNode(hasText(text(R.string.hottest), substring = true), useUnmergedTree = true).assertIsDisplayed()
	}

	@Test
	fun `the page and the selection survive a restart`() {
		val scenario = home()
		act(R.string.a11y_previous)
		screen.waitForIdle()
		val before = checkNotNull(selection)
		scenario.recreate()
		screen.waitForIdle()
		check(selection == before)
	}

	@Test
	fun `access with root`() {
		start {
			access = AccessState.DENIED
			root = false
		}
		reach(text(R.string.access_grant))
		screen.onNode(hasText(text(R.string.access_grant))).performClick()
		reach(text(R.string.access_refused))
		app.phone.root = true
		reach(text(R.string.access_grant))
		screen.onNode(hasText(text(R.string.access_grant))).performClick()
		reach(text(R.string.cpu_total))
	}

	@Test
	fun `access with adb continues automatically`() {
		start { access = AccessState.DENIED }
		open(R.string.history)
		waitFor(text(R.string.access))
		app.phone.access = AccessState.ALLOWED
		waitFor(text(R.string.range_day))
	}

	@Test
	fun `usage access that was turned off`() {
		val scenario = home()
		scenario.moveToState(Lifecycle.State.CREATED)
		app.phone.access = AccessState.OFF
		scenario.moveToState(Lifecycle.State.RESUMED)
		waitFor(text(R.string.access_off))
		check(count(R.string.access_grant) == 0)
		screen.onNode(hasText(text(R.string.access_settings))).performClick()
		screen.waitForIdle()
		val intent = shadowOf(app).nextStartedActivity
		check(intent.action == Settings.ACTION_USAGE_ACCESS_SETTINGS && intent.data == Uri.parse("package:${app.packageName}"))
		app.phone.access = AccessState.ALLOWED
		waitFor(text(R.string.range_day))
	}

	@Test
	fun `reading can be repeated`() {
		start { history = null }
		open(R.string.history)
		waitFor(text(R.string.failed))
		app.phone.history = sample()
		screen.onNode(hasText(text(R.string.retry))).performClick()
		waitFor(text(R.string.range_day))
	}

	@Test
	fun `a phone without sensors shows the battery`() {
		start {
			temperatures = Temperatures(null, null, null)
			load = null
			history = EMPTY
		}
		reach(text(R.string.battery))
		check(count(R.string.skin) == 0 && count(R.string.cpu) == 0 && count(R.string.cpu_use) == 0)
		open(R.string.history)
		waitFor(text(R.string.empty))
	}

	@Test
	fun `throttling is updated`() {
		start()
		app.phone.throttled = true
		app.phone.battery = Battery(80, BatteryManager.BATTERY_STATUS_CHARGING, true, 41f, 4.6, 4.3)
		waitFor(text(R.string.throttled))
	}

	@Test
	fun `the power is that of the battery in both directions`() {
		start()
		fun shown(name: Int, value: String) = waitFor(value).also { screen.onNode(hasText(text(name)) and hasText(value)).assertIsDisplayed() }
		shown(R.string.used_power, "1.6\u00a0W")
		check(count(R.string.charging) == 0)
		app.phone.battery = Battery(80, BatteryManager.BATTERY_STATUS_CHARGING, true, 41f, 4.6, 4.3)
		app.phone.input = 23.4
		shown(R.string.charging_power, "20\u00a0W")
		screen.onNode(hasText(text(R.string.input_power, "23\u00a0W"), substring = true)).assertIsDisplayed()
		// The charger provides less than the phone uses.
		app.phone.battery = Battery(80, BatteryManager.BATTERY_STATUS_CHARGING, true, 41f, -.5, 4.0)
		shown(R.string.discharging_power, "2.0\u00a0W")
		screen.onNode(hasText(text(R.string.plugged_discharging), substring = true)).assertIsDisplayed()
	}

	@Test
	fun `the course starts again when a charger is connected`() {
		start()
		screen.mainClock.advanceTimeBy(10_000)
		check(app.live.power.values.size > 9 && app.live.power.values.all { it.second > 0 })
		app.phone.battery = Battery(80, BatteryManager.BATTERY_STATUS_CHARGING, true, 41f, 4.6, 4.3)
		screen.mainClock.advanceTimeBy(1_000)
		check(app.live.power.values.size == 1)
	}

	@Test
	fun `the course does not contain the current from before`() {
		start()
		app.phone.battery = Battery(80, BatteryManager.BATTERY_STATUS_CHARGING, true, 41f, -.4, 4.0, settled = false)
		screen.mainClock.advanceTimeBy(2_000)
		check(app.live.power.values.isEmpty())
	}

	@Test
	fun `nothing is measured while it is not displayed`() {
		val scenario = start()
		fun runs(expected: Boolean) {
			val before = app.phone.time
			screen.mainClock.advanceTimeBy(10_000)
			screen.waitForIdle()
			check(app.phone.time > before == expected)
		}
		runs(true)
		open(R.string.history)
		screen.waitForIdle()
		runs(false)
		scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
		screen.waitForIdle()
		runs(true)
		scenario.moveToState(Lifecycle.State.CREATED)
		runs(false)
	}

	@Test
	fun `processes of the same app are one row`() {
		start()
		reach("9.2%")
		screen.onNode(hasText("Video") and hasText("9.2%")).assertIsDisplayed()
		// Less than 0.1 %
		check(app.live.apps.any { it.owner.label == "Mail" })
		screen.onAllNodes(hasText("Mail")).assertCountEquals(0)
	}

	@Test
	fun `without root the parts of the system are one row`() {
		start { root = false }
		reach("9.2%")
		screen.onNode(hasText("Video") and hasText("9.2%")).assertIsDisplayed()
		reach(text(R.string.uid_system))
		reach(text(R.string.uid_root))
	}

	/** The time in milliseconds after which the load is displayed. */
	private fun wait(root: Boolean): Long {
		start { this.root = root }
		screen.waitUntil(10_000) { app.live.load != null }
		return app.phone.time
	}

	@Test
	fun `the load is displayed soon`() = check(wait(false) <= 3_000)

	@Test
	fun `the load is displayed soon with root, and then by process`() {
		check(wait(true) <= 3_000)
		check(app.live.apps.none { it.owner.label == "exampled" })
		reach("exampled")
	}

	/** Opens the page of an app from the history. */
	private fun openVideo() {
		reach("Video")
		screen.onNode(hasText("Video") and hasText(text(R.string.screen_time_of, ""), substring = true)).performClick()
		waitFor(text(R.string.app_info))
	}

	/** Leaves the page in several ways and returns after a short time. The load must be displayed at once and be up to date soon. */
	private fun returns(root: Boolean) {
		val scenario = start { this.root = root }
		fun check(leave: () -> Unit, back: () -> Unit) {
			screen.waitUntil(10_000) { app.live.load != null }
			leave()
			screen.waitForIdle()
			val before = checkNotNull(app.live.load)
			app.phone.total = before + 1
			val time = app.phone.time
			back()
			screen.waitForIdle()
			check(app.live.load != null)
			screen.waitUntil(10_000) { app.live.load != before }
			check(app.live.load == before + 1 && app.phone.time - time <= 1_000)
		}
		val back = { scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }; Unit }
		check({ open(R.string.history) }, back)
		check({ open(R.string.history); openVideo() }, { back(); screen.waitForIdle(); open(R.string.now) })
		check({ open(R.string.battery) }, { open(R.string.now) })
		check({ scenario.moveToState(Lifecycle.State.CREATED) }, { scenario.moveToState(Lifecycle.State.RESUMED) })
	}

	@Test
	fun `the load is displayed at once after a short absence`() = returns(false)

	@Test
	fun `the load is displayed at once after a short absence with root`() = returns(true)

	@Test
	fun `the load is not displayed at once after a long absence`() {
		start { root = false }
		screen.waitUntil(10_000) { app.live.load != null }
		open(R.string.history)
		screen.waitForIdle()
		app.phone.time += 60_000
		app.phone.duration = 60_000
		open(R.string.now)
		screen.waitForIdle()
		check(app.live.load == null)
		app.phone.duration = 1_000
		screen.waitUntil(10_000) { app.live.load != null }
	}

	@Test
	fun `the about page does not interrupt the measurements`() {
		start()
		screen.waitUntil(10_000) { app.live.load != null }
		screen.onNode(hasContentDescription(text(R.string.about))).performClick()
		screen.waitForIdle()
		val time = app.phone.time
		screen.mainClock.advanceTimeBy(60_000)
		screen.waitForIdle()
		check(app.phone.time - time >= 55_000)
		check(app.store.records == null)
	}

	@Test
	fun `a load that is not from now is not displayed`() {
		start { duration = 200_000 }
		screen.mainClock.advanceTimeBy(20_000)
		screen.waitForIdle()
		check(app.live.load == null)
		app.phone.duration = 5_000
		reach(text(R.string.cpu_total))
	}

	@Test
	fun `a phone without a charge counter does not show shares`() {
		home { history = sample().run { History(points.map { it.copy(charge = 0) }, parts, foreground, work, breaks, emptyList(), end) } }
		scrollTo(text(R.string.device))
		check(count(R.string.apps) == 0 && count(R.string.used_power) == 0)
	}

	@Test
	fun `a warm period names the apps that used the most energy`() {
		home()
		val records = checkNotNull(app.store.records)
		val peak = records.history.peaks(Range.DAY.of(checkNotNull(records.history.period)), 1).single()
		val apps = checkNotNull(records.estimate.summary(peak.period)).apps.take(3)
		var card = hasClickAction() and hasText(app.degrees(peak.temperature))
		for (use in apps) card = card and hasText("${records.app(use.uid).label} ${app.share(use.share)}")
		screen.onNode(card).assertIsDisplayed()
	}

	@Test
	fun `removed apps are one row without app info`() {
		home { history = sample().combine(mapOf(VIDEO to 10_500, CHAT to 10_501)) }
		scrollTo(text(R.string.apps_removed))
		screen.onNode(hasText(text(R.string.apps_removed)) and hasText(text(R.string.screen_time_of, ""), substring = true)).performClick()
		screen.waitForIdle()
		screen.assertHeading(text(R.string.apps_removed))
		check(count(R.string.energy) == 1 && count(R.string.app_info) == 0)
	}

	private fun battery(setUp: FakeSource.() -> Unit) {
		home(setUp)
		open(R.string.battery)
		screen.waitForIdle()
	}

	private fun FakeSource.full(vararg charges: Int) {
		history = sample().run { History(points, parts, foreground, work, breaks, charges.mapIndexed { i, it -> Full(i * 86_400_000L, it) }, end) }
	}

	private fun count(id: Int) = screen.onAllNodes(hasText(text(id)), useUnmergedTree = true).fetchSemanticsNodes().size

	@Test
	fun `the losses add up to the design capacity`() {
		battery {
			full(4_930, 4_300, 4_882)
			gauge = Gauge(5_400, 5_052)
		}
		screen.onNode(hasText("90% of the rated capacity of 5,400\u00a0mAh"), useUnmergedTree = true).assertIsDisplayed()
		screen.onNode(hasText(text(R.string.reserved)) and hasText("170\u00a0mAh")).assertIsDisplayed()
		screen.onNode(hasText(text(R.string.aged)) and hasText("348\u00a0mAh")).assertIsDisplayed()
	}

	@Test
	fun `a loss that is not positive is left out`() {
		battery {
			full(5_100)
			gauge = Gauge(5_400, 5_052)
		}
		check(count(R.string.reserved) == 0 && count(R.string.aged) == 1)
	}

	@Test
	fun `without root there are no losses`() {
		battery {
			full(5_200)
			root = false
		}
		check(count(R.string.reserved) == 0 && count(R.string.aged) == 0)
		screen.onNode(hasText("102% of the rated capacity of 5,100\u00a0mAh"), useUnmergedTree = true).assertIsDisplayed()
	}

	@Test
	fun `the estimate of the system if the battery was never full`() {
		battery { full() }
		check(count(R.string.system_estimate) == 1 && count(R.string.fulls) == 0)
	}

	private fun SemanticsNodeInteractionsProvider.assertHeading(text: String) = onNode(hasText(text) and isHeading()).assertIsDisplayed()
}
