// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.BatteryManager
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import io.github.aliothlab.batterymonitor.core.CpuLoad
import io.github.aliothlab.batterymonitor.core.Gauge
import io.github.aliothlab.batterymonitor.core.History
import io.github.aliothlab.batterymonitor.core.ProcessTime
import io.github.aliothlab.batterymonitor.core.Statistics
import io.github.aliothlab.batterymonitor.core.Temperatures
import io.github.aliothlab.batterymonitor.data.AppInfo
import io.github.aliothlab.batterymonitor.data.Battery
import io.github.aliothlab.batterymonitor.data.Catalog
import io.github.aliothlab.batterymonitor.data.Live
import io.github.aliothlab.batterymonitor.data.AccessState
import io.github.aliothlab.batterymonitor.data.Owner
import io.github.aliothlab.batterymonitor.data.Packages
import io.github.aliothlab.batterymonitor.data.Root
import io.github.aliothlab.batterymonitor.data.Source
import java.io.File
import java.io.IOException
import kotlin.math.sin
import kotlinx.coroutines.awaitCancellation

/** A phone with the given state. */
class FakeSource : Source {
	var access = AccessState.ALLOWED
	/** Whether root access is granted. */
	var root = true
	var battery: Battery? = Battery(36, BatteryManager.BATTERY_STATUS_DISCHARGING, false, 36.9f, -.413, 3.92)
	/** Power in W that comes from the charger. */
	var input: Double? = null
	/** Null if it is not measured. */
	var load: List<Pair<String, Double>>? = LOAD
	/** The load of all processes in percent. */
	var total = 23.4
	/** Time in milliseconds for which the load was measured. */
	var duration = 5_000L

	/** The commands that have measured the load. The first result of each also contains the time before. */
	private val measured = HashSet<String>()
	private fun period(command: String) = if (measured.add(command)) 200_000 else duration

	var throttled = false
	/** Whether reading the history never ends. */
	var slow = false
	/** Null if it cannot be read. */
	var history: History? = sample()
	var temperatures: Temperatures? = Temperatures(36.2f, 58.2f, 39f)

	var gauge: Gauge? = Gauge(5_100, 4_905)

	override fun access() = access

	/** Time in milliseconds, which passes with every measurement of the battery. */
	var time = 0L

	/** Whether the measurements change with the time. */
	var moving = false

	/** A made-up course around 1. */
	private fun course() = if (moving) 1 + .22 * sin(time / 9e3) * sin(time / 31e3) + (if (time / 1000 % 97 in 0..14) .55 else 0.0) + .05 * sin(time * 1.7) else 1.0

	override fun battery(): Battery? {
		time += 1_000
		return battery?.run { copy(temperature = temperature - if (moving) (300_000 - time) / 4e5f else 0f, current = current?.times(course())) }
	}

	override fun throttled() = throttled

	override suspend fun history(): History {
		if (slow) awaitCancellation()
		return history ?: throw IOException()
	}

	override suspend fun statistics() = Statistics(
		System.currentTimeMillis() - 26 * 60 * 60_000L, 4_655, PROCESSES.mapValues { (_, all) -> all.map { (name, minutes) -> ProcessTime(name, minutes * 60_000L) } },
	)

	override suspend fun ratedCapacity() = 5_100

	override fun cycles() = 214

	/** By UID. The system has some more of them. */
	override suspend fun load() = load?.let { load ->
		CpuLoad(period("batterystats"), total, load.groupBy({ (name, _) -> name.removePrefix("com.example.a").substringBefore(':').toIntOrNull() ?: if ('/' in name || name == "kworker") 0 else 1_000 + name.length }, { it.second }).mapValues { it.value.sum() })
	}

	override suspend fun temperatures() = (temperatures ?: throw IOException()).run {
		if (moving) copy(skin = skin?.minus((300_000 - time) / 2e5f), cpu = cpu?.plus(12 * (course().toFloat() - 1))) else this
	}

	override suspend fun root() = if (root) object : Root {
		override suspend fun allow() = true.also { access = AccessState.ALLOWED }

		override suspend fun gauge() = gauge

		override suspend fun input() = input?.times(course())

		override suspend fun load() = load?.let { CpuLoad(period("cpuinfo"), total, it.toMap()) }

		override fun close() = Unit
	} else null
}

/** Share of the CPU time in percent. */
private val LOAD = listOf(
	"com.example.a$VIDEO" to 7.8, "surfaceflinger" to 3.6, "system" to 3.1, "vendor.qti.hardware.display.composer-service" to 1.7, "com.example.a$VIDEO:remote" to 1.4, "media.codec" to 1.3,
	"kworker" to 1.1, "com.example.a$CHAT" to .6, "exampled" to .4, "irq/341-example" to .3, "com.example.a$MAIL" to .05,
)

/** CPU time in minutes. */
private val PROCESSES = mapOf(
	1_000 to listOf("system" to 41, "surfaceflinger" to 22, "vendor.qti.hardware.display.composer-service" to 9, "servicemanager" to 4, "android.hardware.sensors-service.multihal" to 3, "statsd" to 1),
	0 to listOf("kworker" to 18, "irq/341-example" to 7, "kswapd0" to 5, "zygote64" to 3, "netd" to 2, "example_thread" to 1),
)

/** The app on a phone with a [FakeSource] and made-up apps. */
class TestApp : App() {
	val phone = FakeSource()
	override val live by lazy { Live(source(), catalog()) { phone.time } }

	override fun source() = phone

	override fun catalog() = object : Catalog {
		private val packages = Packages(this@TestApp)
		private val names = if (resources.configuration.locales[0].language == "zh") CHINESE else ENGLISH

		override fun find(uid: Int, process: String?, packageName: String?) = names[uid]?.let { AppInfo(uid, it, "com.example.a$uid") } ?: packages.find(uid, process, packageName)

		override fun owner(process: String) = process.substringBefore(':').let { name -> names[name.removePrefix("com.example.a").toIntOrNull()]?.let { Owner(it, name) } } ?: packages.owner(process)

		override fun icon(packageName: String): Drawable {
			val uid = packageName.removePrefix("com.example.a").toIntOrNull() ?: return packages.icon(packageName)
			val bitmap = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
			val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.HSVToColor(floatArrayOf(uid * 47f % 360, .62f, .72f)) }
			Canvas(bitmap).run {
				drawRoundRect(0f, 0f, 192f, 192f, 56f, 56f, paint)
				paint.color = Color.WHITE
				paint.textSize = 96f
				paint.textAlign = Paint.Align.CENTER
				drawText(names.getValue(uid).take(1), 96f, 130f, paint)
			}
			return BitmapDrawable(resources, bitmap)
		}
	}

	private companion object {
		val CHINESE = mapOf(CHAT to "聊天", VIDEO to "视频", GAME to "游戏", MAPS to "地图", BROWSER to "浏览器", SHOP to "购物", MUSIC to "音乐", MAIL to "邮件", PHOTOS to "相册")
		val ENGLISH = mapOf(CHAT to "Chat", VIDEO to "Video", GAME to "Game", MAPS to "Maps", BROWSER to "Browser", SHOP to "Shop", MUSIC to "Music", MAIL to "Mail", PHOTOS to "Photos")
	}
}

/** Saves a screenshot to build/screens. */
fun SemanticsNodeInteractionsProvider.shoot(name: String) {
	val file = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }
	val image = onAllNodes(isRoot())[0].captureToImage().asAndroidBitmap()
	file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
}
