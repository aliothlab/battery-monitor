// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import io.github.aliothlab.batterymonitor.R
import io.github.aliothlab.batterymonitor.core.PER_USER

/** An app or a system process. [packageName] is null if it is not an app or its name is unknown. */
data class AppInfo(val uid: Int, val label: String, val packageName: String?, val removed: Boolean = false)

/** To what a process belongs: the app with the [packageName], or a part of the system. [label] is the name of the process if this is unknown. */
data class Owner(val label: String, val packageName: String?)

interface Catalog {
	/** [process] is a process of the UID and [packageName] an app that has used it, if known. */
	fun find(uid: Int, process: String?, packageName: String?): AppInfo

	fun owner(process: String): Owner

	/** All parts of the system except for the kernel and root are one. */
	fun owner(uid: Int): Owner = find(if (isSystem(uid % PER_USER)) Process.SYSTEM_UID else uid, null, null).let { Owner(it.label, it.packageName) }

	fun icon(packageName: String): Drawable
}

class Packages(private val context: Context) : Catalog {
	private val pm = context.packageManager
	private val users = context.getSystemService(UserManager::class.java)

	override fun find(uid: Int, process: String?, packageName: String?): AppInfo {
		val id = uid % PER_USER
		if (id == Process.ROOT_UID) return AppInfo(uid, context.getString(R.string.uid_root), null)
		if (id == Process.SYSTEM_UID) return AppInfo(uid, context.getString(R.string.uid_system), null)
		// An app has the same ID for all users. Android does not tell what other users have installed.
		val packages = pm.getPackagesForUid(Process.myUid() / PER_USER * PER_USER + id).orEmpty().sorted()
		// Several packages can share a UID.
		val main = packages.find { pm.getLaunchIntentForPackage(it) != null } ?: packages.firstOrNull()
			?: return if (isApp(uid)) missing(uid, packageName) else AppInfo(uid, process?.let { owner(it).label } ?: context.getString(R.string.uid_process, id), null)
		val label = label(main) ?: main
		return if (isOwn(uid)) AppInfo(uid, label, main) else foreign(uid, label, main)
	}

	/** An app of another user. Android has its own names for those in a profile, for example for work. */
	private fun foreign(uid: Int, label: String, packageName: String?): AppInfo {
		val user = UserHandle.getUserHandleForUid(uid)
		val badged = if (user in users.userProfiles) pm.getUserBadgedLabel(label, user).toString() else label
		return AppInfo(uid, if (badged != label) badged else context.getString(R.string.app_other_user, label), packageName)
	}

	/** An app that this user has not installed with this [uid]. */
	private fun missing(uid: Int, packageName: String?): AppInfo {
		val info = packageName?.let(::info)
		val label = info?.loadLabel(pm)?.toString() ?: packageName
		return when {
			// It is unknown whether the other user still has it.
			!isOwn(uid) -> foreign(uid, label ?: context.getString(R.string.app_unknown), packageName)
			label == null -> AppInfo(uid, context.getString(R.string.apps_removed), null, true)
			// It has got another UID when it was installed again.
			info != null && info.flags and ApplicationInfo.FLAG_INSTALLED != 0 -> AppInfo(info.uid, label, packageName)
			else -> AppInfo(uid, context.getString(R.string.app_removed, label), packageName, true)
		}
	}

	/** Also finds apps that are only installed for another user, or were uninstalled while the system has kept their data. */
	private fun info(packageName: String) = try {
		pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(PackageManager.MATCH_UNINSTALLED_PACKAGES.toLong()))
	} catch (_: PackageManager.NameNotFoundException) {
		null
	}

	private fun label(packageName: String) = info(packageName)?.loadLabel(pm)?.toString()

	override fun owner(process: String): Owner {
		purpose(process)?.let { return Owner(context.getString(it), null) }
		// The processes of an app can have a suffix.
		val packageName = process.substringBefore(':')
		return label(packageName)?.let { Owner(it, packageName) } ?: Owner(process, null)
	}

	override fun icon(packageName: String): Drawable = info(packageName)?.loadIcon(pm) ?: pm.defaultActivityIcon
}

/** Users that are defined in android_filesystem_config.h, except for those that anyone can use (AID_OEM_RESERVED). */
private fun isSystem(id: Int) = id != Process.ROOT_UID && id < Process.FIRST_APPLICATION_UID && id !in 2_900..2_999 && id !in 5_000..5_999

/** Whether the [uid] belongs to the user of this app. */
fun isOwn(uid: Int) = uid / PER_USER == Process.myUid() / PER_USER

fun isApp(uid: Int) = uid % PER_USER >= Process.FIRST_APPLICATION_UID

/** For each UID, the one under which its use is counted. Those of the same app, and of all apps without a name, are combined. */
fun Map<Int, AppInfo>.combined(): Map<Int, Int> {
	val first = HashMap<AppInfo, Int>()
	return mapValues { (uid, info) -> if (isApp(uid)) first.getOrPut(info.copy(uid = uid / PER_USER)) { info.uid } else uid }
}
