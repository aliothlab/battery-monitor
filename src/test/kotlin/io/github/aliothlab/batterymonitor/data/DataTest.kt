// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.data

import android.app.AppOpsManager
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.os.UserHandle
import android.os.UserManager
import io.github.aliothlab.batterymonitor.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowUserManager

/** Robolectric does not have the names of Android for apps in a profile. */
@Implements(UserManager::class)
class Badges : ShadowUserManager() {
	@Implementation
	fun getBadgedLabelForUser(label: CharSequence, user: UserHandle): CharSequence = "Work $label"
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [37])
class DataTest {
	private val context: Context = RuntimeEnvironment.getApplication()
	private val shadow = shadowOf(context.packageManager)
	private val packages = Packages(context)

	private fun install(uid: Int, name: String, label: String? = null, launcher: Boolean = false) {
		shadow.installPackage(PackageInfo().apply {
			packageName = name
			applicationInfo = ApplicationInfo().also {
				it.packageName = name
				it.uid = uid
				it.nonLocalizedLabel = label
			}
		})
		if (launcher) ComponentName(name, "Main").let {
			shadow.addActivityIfNotPresent(it)
			shadow.addIntentFilterForActivity(it, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
		}
		shadow.setPackagesForUid(uid, *(context.packageManager.getPackagesForUid(uid).orEmpty().toSet() + name).toTypedArray())
	}

	@Test
	fun `an app with several packages is the one with a launcher icon`() {
		install(10_200, "com.example.a", "A")
		install(10_200, "com.example.b", "B", launcher = true)
		install(10_201, "com.example.d", "D")
		install(10_201, "com.example.c", "C")
		assertEquals(AppInfo(10_200, "B", "com.example.b"), packages.find(10_200, null, null))
		assertEquals("com.example.c", packages.find(10_201, null, null).packageName)
	}

	@Test
	@Config(shadows = [Badges::class])
	fun `apps of profiles and other users`() {
		install(10_200, "com.example.a", "A")
		// Android only allows apps to look up the UIDs of their own user.
		assertNull(context.packageManager.getPackagesForUid(1_010_200))
		fun other(uid: Int, label: String, packageName: String?) = AppInfo(uid, context.getString(R.string.app_other_user, label), packageName)
		assertEquals(other(1_010_200, "A", "com.example.a"), packages.find(1_010_200, null, null))
		// not installed by this user
		assertEquals(other(1_010_201, "com.example.b", "com.example.b"), packages.find(1_010_201, null, "com.example.b"))
		assertEquals(other(1_010_202, context.getString(R.string.app_unknown), null), packages.find(1_010_202, null, null))
		shadowOf(context.getSystemService(UserManager::class.java)).addProfile(0, 10, "Work", 0)
		assertEquals("Work A", packages.find(1_010_200, null, null).label)
	}

	@Test
	fun `removed apps`() {
		install(10_300, "com.example.a", "A")
		shadow.setPackagesForUid(10_300)
		// The system has kept the data.
		shadow.getInternalMutablePackageInfo("com.example.a").applicationInfo!!.flags = 0
		assertEquals(AppInfo(10_300, context.getString(R.string.app_removed, "A"), "com.example.a", true), packages.find(10_300, null, "com.example.a"))
		assertEquals(AppInfo(10_301, context.getString(R.string.app_removed, "com.example.b"), "com.example.b", true), packages.find(10_301, null, "com.example.b"))
		assertEquals(AppInfo(10_302, context.getString(R.string.apps_removed), null, true), packages.find(10_302, null, null))
	}

	@Test
	fun `an app that was installed again has another UID`() {
		install(10_310, "com.example.a", "A")
		assertEquals(packages.find(10_310, null, null), packages.find(10_309, null, "com.example.a"))
	}

	@Test
	fun `UIDs of the same app and removed apps without a name are combined`() {
		install(10_310, "com.example.a", "A")
		val names = mapOf(10_309 to "com.example.a", 10_320 to "com.example.b", 10_321 to "com.example.b", 1_010_321 to "com.example.b")
		val uids = listOf(1_013, 1_041, 10_309, 10_310, 10_320, 10_321, 10_330, 10_331, 1_010_321)
		assertEquals(
			mapOf(1_013 to 1_013, 1_041 to 1_041, 10_309 to 10_310, 10_310 to 10_310, 10_320 to 10_320, 10_321 to 10_320, 10_330 to 10_330, 10_331 to 10_330, 1_010_321 to 1_010_321),
			uids.associateWith { packages.find(it, "audioserver", names[it]) }.combined(),
		)
	}

	@Test
	fun `UIDs without an app`() {
		assertEquals(context.getString(R.string.uid_root), packages.find(0, "kworker", null).label)
		install(1_000, "android")
		assertEquals(AppInfo(1_000, context.getString(R.string.uid_system), null), packages.find(1_000, "system", null))
		assertEquals(context.getString(R.string.audio_service), packages.find(1_041, "audioserver", null).label)
		assertEquals("exampled", packages.find(1_999, "exampled", null).label)
		assertEquals(context.getString(R.string.uid_process, 1_999), packages.find(1_999, null, null).label)
	}

	@Test
	fun `the purpose of processes`() {
		install(10_200, "com.example.a", "A")
		assertEquals(Owner("A", "com.example.a"), packages.owner("com.example.a:remote"))
		assertEquals(Owner("example", null), packages.owner("example"))
		assertEquals(R.string.process_system, purpose("system"))
		assertNull(purpose("system_app"))
		assertEquals(R.string.process_irq, purpose("irq/341-example"))
		assertEquals(R.string.process_kswapd, purpose("kswapd0"))
		assertEquals(R.string.process_composer, purpose("vendor.qti.hardware.display.composer-service"))
	}

	@Test
	fun `the rated capacity`() {
		assertEquals(5240, ratedCapacity(sequenceOf("Power Profile: ", "  battery.capacity=5240.0", "  screen.on=100")))
		for (line in listOf("  screen.on=100", "  battery.capacity=2.0")) assertNull(ratedCapacity(sequenceOf("Power Profile: ", line)))
		assertTrue(PIXEL_CAPACITIES.values.all { it in 4_000..5_500 })
	}

	@Test
	fun `usage access can be turned off in the settings`() {
		val source = AndroidSource(context)
		fun turn(mode: Int) = shadowOf(context.getSystemService(AppOpsManager::class.java)).setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, context.applicationInfo.uid, context.packageName, mode)
		turn(AppOpsManager.MODE_ALLOWED)
		assertEquals(AccessState.DENIED, source.access())
		shadowOf(context as Application).grantPermissions(*PERMISSIONS.toTypedArray())
		for ((mode, state) in mapOf(AppOpsManager.MODE_DEFAULT to AccessState.ALLOWED, AppOpsManager.MODE_IGNORED to AccessState.OFF, AppOpsManager.MODE_ALLOWED to AccessState.ALLOWED)) {
			turn(mode)
			assertEquals(state, source.access())
		}
	}

	@Test
	fun `both permissions are granted for the current user`() = assertEquals(
		"pm grant --user 0 ${context.packageName} android.permission.DUMP && pm grant --user 0 ${context.packageName} android.permission.PACKAGE_USAGE_STATS", context.grant,
	)
}
