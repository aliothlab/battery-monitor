// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor

import android.os.BatteryManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.test.core.app.ActivityScenario
import io.github.aliothlab.batterymonitor.core.Temperatures
import io.github.aliothlab.batterymonitor.data.AccessState
import io.github.aliothlab.batterymonitor.data.Battery
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Checks all pages in all layouts for truncated text. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37], application = TestApp::class)
class LayoutTest {
	@get:Rule
	val screen = createEmptyComposeRule()
	private val app get() = RuntimeEnvironment.getApplication() as TestApp
	private val cut = mutableListOf<String>()

	private fun look(name: String) {
		screen.waitForIdle()
		screen.shoot(name)
		for (node in screen.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true).fetchSemanticsNodes()) {
			val layouts = mutableListOf<TextLayoutResult>()
			check(node.config[SemanticsActions.GetTextLayoutResult].action!!(layouts))
			val layout = layouts.first()
			val text = node.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: continue
			if (layout.isCut && layout.layoutInput.overflow != TextOverflow.Ellipsis) cut += "$name: $text"
		}
	}

	/** Ignores rounding errors. */
	private val TextLayoutResult.isCut
		get() = multiParagraph.height > size.height + 2 || (0..<lineCount).any { getLineRight(it) - getLineLeft(it) > size.width + 2 }

	private fun text(id: Int) = app.getString(id)

	private fun scrollTo(text: String) = screen.onAllNodes(hasScrollToIndexAction())[0].performScrollToNode(hasText(text))

	private fun start(setUp: FakeSource.() -> Unit = {}) {
		app.phone.setUp()
		ActivityScenario.launch(MainActivity::class.java)
	}

	private fun tour(kind: String, setUp: FakeSource.() -> Unit = {}) {
		start {
			moving = true
			setUp()
		}
		screen.mainClock.advanceTimeBy(300_000)
		screen.waitUntil(10_000) { app.live.apps.isNotEmpty() }
		look("$kind-now")
		scrollTo("0.6%")
		look("$kind-cpu")
		screen.onNode(hasText(text(R.string.history)) and hasClickAction()).performClick()
		screen.waitUntil(10_000) { app.store.records != null }
		look("$kind-history")
		scrollTo(text(R.string.peaks))
		screen.onAllNodes(hasText("℃", substring = true) and hasClickAction())[0].performClick()
		look("$kind-peak")
		scrollTo(text(R.string.device))
		look("$kind-details")
		scrollTo(text(R.string.uid_system))
		screen.onNode(hasText(text(R.string.uid_system))).performClick()
		look("$kind-app")
		screen.onNode(hasContentDescription(text(R.string.a11y_back))).performClick()
		screen.onNode(hasText(text(R.string.battery)) and hasClickAction()).performClick()
		look("$kind-battery")
		assertEquals(emptyList<String>(), cut)
	}

	@Test
	@Config(qualifiers = "zh-rCN-w412dp-h892dp-xhdpi")
	fun `Chinese, light`() = tour("zh-light")

	@Test
	@Config(qualifiers = "en-rUS-w412dp-h892dp-night-xhdpi")
	fun `English, dark`() = tour("en-dark") { root = false }

	/** A state of the first page, or of the history, that is reached when [text] is displayed. */
	private fun state(name: String, text: Int, history: Boolean = false, setUp: FakeSource.() -> Unit) {
		start(setUp)
		if (app.phone.moving) screen.mainClock.advanceTimeBy(300_000)
		if (history) screen.onNode(hasText(text(R.string.history)) and hasClickAction()).performClick()
		screen.waitUntil(10_000) { runCatching { scrollTo(text(text)) }.isSuccess }
		look(name)
		assertEquals(emptyList<String>(), cut)
	}

	private fun FakeSource.heatUp() {
		battery = Battery(78, BatteryManager.BATTERY_STATUS_CHARGING, true, 41.2f, 5.42, 4.31)
		input = 26.8
		moving = true
		temperatures = Temperatures(43.5f, 88f, 39f)
		throttled = true
	}

	@Test
	@Config(qualifiers = "zh-rCN-w412dp-h892dp-night-xhdpi")
	fun `Chinese, dark, throttled`() = state("zh-dark-hot", R.string.throttled) { heatUp() }

	@Test
	@Config(qualifiers = "en-rUS-w412dp-h892dp-xhdpi")
	fun `English, light, throttled`() = state("en-light-hot", R.string.throttled) { heatUp() }

	@Test
	@Config(qualifiers = "zh-rCN-w412dp-h892dp-xhdpi")
	fun `Chinese, not allowed`() = state("zh-access", R.string.access) { access = AccessState.DENIED }

	@Test
	@Config(qualifiers = "en-rUS-w360dp-h640dp-night-xhdpi", fontScale = 2f)
	fun `English, not allowed, large text`() = state("en200-access", R.string.access) { access = AccessState.DENIED }

	@Test
	@Config(qualifiers = "zh-rCN-w412dp-h892dp-xhdpi")
	fun `Chinese, turned off`() = state("zh-off", R.string.access_off) { access = AccessState.OFF }

	@Test
	@Config(qualifiers = "en-rUS-w360dp-h640dp-night-xhdpi", fontScale = 2f)
	fun `English, turned off, large text`() = state("en200-off", R.string.access_off) { access = AccessState.OFF }

	@Test
	@Config(qualifiers = "zh-rCN-w412dp-h892dp-xhdpi")
	fun `Chinese, failed`() = state("zh-failed", R.string.failed, true) { history = null }

	@Test
	@Config(qualifiers = "zh-rCN-w412dp-h892dp-xhdpi")
	fun `Chinese, empty`() = state("zh-empty", R.string.empty, true) { history = EMPTY }

	@Test
	@Config(qualifiers = "zh-rCN-w892dp-h412dp-land-xhdpi")
	fun `Chinese, landscape`() = tour("zh-land")

	@Test
	@Config(qualifiers = "en-rUS-w360dp-h640dp-xhdpi", fontScale = 2f)
	fun `English, small, large text`() = tour("en200")

	@Test
	@Config(qualifiers = "zh-rCN-w360dp-h640dp-xhdpi", fontScale = 2f)
	fun `Chinese, small, large text`() = tour("zh200")
}
