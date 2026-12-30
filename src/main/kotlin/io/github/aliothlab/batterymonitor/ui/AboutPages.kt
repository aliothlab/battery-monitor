// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aliothlab.batterymonitor.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The libraries in the app, all with the Apache license 2.0. */
private val LIBRARIES = listOf("Jetpack Compose", "Kotlin", "kotlinx.coroutines", "Material Symbols")

@Composable
fun AboutPage(open: (Page) -> Unit, onBack: () -> Unit) {
	val context = LocalContext.current
	val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName }
	ListPage(stringResource(R.string.app_name), version, onBack) {
		item(key = "licenses") { GroupLabel(stringResource(R.string.licenses)) }
		items(LIBRARIES.size, { LIBRARIES[it] }) { Row(it, LIBRARIES.size, LIBRARIES[it], summary = "Apache-2.0", onClick = { open(Page.License(LIBRARIES[it])) }) }
	}
}

@Composable
fun LicensePage(name: String, onBack: () -> Unit) {
	val resources = LocalResources.current
	val text by produceState(emptyList()) {
		value = withContext(Dispatchers.IO) { resources.openRawResource(R.raw.apache_2_0).bufferedReader().readText().trim('\n').split(BLANK) }
	}
	ListPage(name, null, onBack) {
		items(text) { paragraph ->
			Text(
				paragraph.trimIndent().lineSequence().joinToString(" ") { it.trim() }, Modifier.fillMaxWidth().padding(8.dp, 4.dp),
				MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
			)
		}
	}
}

private val BLANK = Regex("\\n\\s*\\n")
