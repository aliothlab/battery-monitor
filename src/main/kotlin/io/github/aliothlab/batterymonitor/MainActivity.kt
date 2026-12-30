// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor

import android.app.ActivityManager
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.aliothlab.batterymonitor.ui.Root

class MainActivity : ComponentActivity() {
	override fun onCreate(savedInstanceState: Bundle?) {
		enableEdgeToEdge()
		super.onCreate(savedInstanceState)
		// The usage of apps is private.
		setRecentsScreenshotEnabled(false)
		val app = application as App
		setContent { Root(app.store, app.live, app.icons) }
	}

	/** The page updates itself. The window and the entry in the recent apps only use the initial colors. */
	override fun onConfigurationChanged(newConfig: Configuration) {
		super.onConfigurationChanged(newConfig)
		window.setBackgroundDrawableResource(R.color.page)
		setTaskDescription(ActivityManager.TaskDescription.Builder().setBackgroundColor(getColor(R.color.page)).build())
	}
}
