// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.aliothlab.batterymonitor.core.Period
import io.github.aliothlab.batterymonitor.data.Live
import io.github.aliothlab.batterymonitor.data.Store
import kotlinx.coroutines.launch

@Composable
fun Root(store: Store, live: Live, icons: Icons) = Theme {
	var stack by rememberSaveable { mutableStateOf(listOf<Page>(Page.Home)) }
	var tab by rememberSaveable { mutableStateOf(Tab.NOW) }
	fun open(page: Page) {
		if (stack.last() != page) stack = stack + page
	}
	fun back() {
		if (stack.size > 1) stack = stack.dropLast(1)
	}

	// Only active while the app is visible. A page that covers the tab does not stop it, so the tab is up to date when the user returns.
	val lifecycle = LocalLifecycleOwner.current.lifecycle
	LaunchedEffect(tab) {
		lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
			if (tab == Tab.NOW) {
				launch { store.awaitAccess() }
				live.follow()
			} else store.follow()
		}
	}
	val scope = rememberCoroutineScope()

	CompositionLocalProvider(LocalIcons provides icons) {
		Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainer) {
			Pages(stack, ::back) { page ->
				// The page must not change while it is open. After the process was restarted, there are no records yet.
				val records = remember(store.records == null) { store.records }
				when (page) {
					Page.Home -> HomePage(tab, { tab = it }, store, live, ::open) { scope.launch { store.load() } }
					Page.About -> AboutPage(::open, ::back)
					is Page.License -> LicensePage(page.library, ::back)
					is Page.App -> records?.takeIf { page.uid in it }?.let { AppPage(it, page.uid, Period(page.start, page.end), ::back) }
				}
			}
		}
	}
}
