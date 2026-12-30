// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationItemIconPosition
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aliothlab.batterymonitor.R
import io.github.aliothlab.batterymonitor.data.AccessState
import io.github.aliothlab.batterymonitor.data.Live
import io.github.aliothlab.batterymonitor.data.Records
import io.github.aliothlab.batterymonitor.data.Store

/** The main pages, which are selected in the navigation bar. */
enum class Tab(@StringRes val title: Int, @DrawableRes val icon: Int) {
	NOW(R.string.now, R.drawable.now),
	HISTORY(R.string.history, R.drawable.history),
	BATTERY(R.string.battery, R.drawable.battery),
}

@Composable
fun HomePage(tab: Tab, select: (Tab) -> Unit, store: Store, live: Live, open: (Page) -> Unit, retry: () -> Unit) = Column {
	val saved = rememberSaveableStateHolder()
	BackHandler(tab != Tab.NOW) { select(Tab.NOW) }
	Crossfade(tab, Modifier.weight(1f), MaterialTheme.motionScheme.defaultEffectsSpec()) {
		saved.SaveableStateProvider(it) {
			when (it) {
				Tab.NOW -> NowPage(live, store, open)
				Tab.HISTORY -> HistoryPage(store, open, retry)
				Tab.BATTERY -> BatteryPage(store, open, retry)
			}
		}
	}
	val position = if (LocalWindowInfo.current.containerDpSize.width >= WIDE) NavigationItemIconPosition.Start else NavigationItemIconPosition.Top
	ShortNavigationBar {
		for (item in Tab.entries) ShortNavigationBarItem(item == tab, { select(item) }, { Icon(painterResource(item.icon), null) }, { Text(stringResource(item.title)) }, iconPosition = position)
	}
}

/** From this width, the labels in the navigation bar are next to the icons. */
private val WIDE = 600.dp

/** Displays the records with [content], or why there are none. */
fun LazyListScope.records(store: Store, retry: () -> Unit, content: (Records) -> Unit) {
	val records = store.records
	when {
		store.access != AccessState.ALLOWED -> item(key = "access") { Access(store) }
		records != null -> content(records)
		store.failed -> item(key = "failed") { Message(stringResource(R.string.failed), stringResource(R.string.retry), retry) }
		else -> item(key = "loading") { Box(Modifier.fillMaxWidth().height(280.dp), Alignment.Center) { CircularProgressIndicator() } }
	}
}
