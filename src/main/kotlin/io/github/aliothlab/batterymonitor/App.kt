// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor

import android.app.Application
import io.github.aliothlab.batterymonitor.data.AndroidSource
import io.github.aliothlab.batterymonitor.data.Catalog
import io.github.aliothlab.batterymonitor.data.Live
import io.github.aliothlab.batterymonitor.data.Packages
import io.github.aliothlab.batterymonitor.data.Source
import io.github.aliothlab.batterymonitor.data.Store
import io.github.aliothlab.batterymonitor.ui.Icons

open class App : Application() {
	val store by lazy { Store(source(), catalog()) }
	open val live by lazy { Live(source(), catalog()) }
	val icons by lazy { Icons(catalog()) }

	protected open fun source(): Source = AndroidSource(this)

	protected open fun catalog(): Catalog = Packages(this)
}
