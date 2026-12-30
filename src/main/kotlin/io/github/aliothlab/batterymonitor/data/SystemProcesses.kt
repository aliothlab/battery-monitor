// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.data

import androidx.annotation.StringRes
import io.github.aliothlab.batterymonitor.R

/** What common processes and kernel threads do, by the start of their names. */
private val PURPOSES = mapOf(
	"system" to R.string.process_system,
	"surfaceflinger" to R.string.process_surfaceflinger,
	"android.hardware.graphics.composer" to R.string.process_composer,
	"vendor.qti.hardware.display.composer" to R.string.process_composer,
	"audioserver" to R.string.audio_service,
	"android.hardware.audio" to R.string.audio_service,
	"media.codec" to R.string.process_codec,
	"media.swcodec" to R.string.process_codec,
	"cameraserver" to R.string.camera,
	"android.hardware.camera" to R.string.camera,
	"android.hardware.sensors" to R.string.process_sensors,
	"android.hardware.thermal" to R.string.process_thermal,
	"android.hardware.wifi" to R.string.wifi,
	"wpa_supplicant" to R.string.wifi,
	"android.hardware.bluetooth" to R.string.bluetooth,
	"netd" to R.string.process_netd,
	"logd" to R.string.process_logd,
	"statsd" to R.string.process_statsd,
	"vold" to R.string.process_vold,
	"installd" to R.string.process_installd,
	"dex2oat" to R.string.process_dex2oat,
	"zygote" to R.string.process_zygote,
	"servicemanager" to R.string.process_servicemanager,
	"hwservicemanager" to R.string.process_servicemanager,
	"kworker" to R.string.process_kworker,
	"ksoftirqd" to R.string.process_irq,
	"irq/" to R.string.process_irq,
	"kswapd" to R.string.process_kswapd,
	"kcompactd" to R.string.process_kswapd,
	"lmkd" to R.string.process_kswapd,
	"rcu" to R.string.process_rcu,
)

/** The purpose of a process of the system, or null if unknown. */
@StringRes
fun purpose(process: String): Int? = PURPOSES.entries.filter { (start, _) ->
	// "system" must not match "system_app".
	process.startsWith(start) && (start.last() == '/' || process.getOrNull(start.length)?.let { it.isLetter() || it == '_' } != true || start == "rcu")
}.maxByOrNull { it.key.length }?.value
