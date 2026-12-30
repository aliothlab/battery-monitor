// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.aliothlab.batterymonitor.R
import io.github.aliothlab.batterymonitor.data.AccessState
import io.github.aliothlab.batterymonitor.data.Store
import io.github.aliothlab.batterymonitor.data.grant
import kotlinx.coroutines.launch

/** Explains how to let the app read the data of the system. */
@Composable
fun Access(store: Store) = Column(Modifier.padding(top = 12.dp)) {
	Card(0, 1) {
		Column(Modifier.fillMaxWidth().padding(4.dp, 8.dp), Arrangement.spacedBy(16.dp)) {
			if (store.access == AccessState.OFF) TurnOn() else Grant(store)
		}
	}
}

@Composable
private fun Title(title: Int, body: Int) {
	Text(stringResource(title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLargeEmphasized)
	Text(stringResource(body), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun ColumnScope.TurnOn() {
	val context = LocalContext.current
	Title(R.string.access_off, R.string.access_off_body)
	Button({ context.openUsageAccess() }, ButtonDefaults.shapes(), Modifier.align(Alignment.End)) { Text(stringResource(R.string.access_settings)) }
}

/** Opens the setting of this app, or the list of apps if the phone does not have a page for each app. */
private fun Context.openUsageAccess() {
	val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
	try {
		startActivity(Intent(intent).setData(Uri.fromParts("package", packageName, null)))
	} catch (_: ActivityNotFoundException) {
		startActivity(intent)
	}
}

@Composable
private fun ColumnScope.Grant(store: Store) {
	val command = "adb shell '${LocalContext.current.grant}'"
	val clipboard = LocalClipboard.current
	val scope = rememberCoroutineScope()
	var refused by remember { mutableStateOf(false) }
	Title(R.string.access, R.string.access_body)
	Text(stringResource(R.string.access_adb), style = MaterialTheme.typography.titleMedium)
	Surface(Modifier.fillMaxWidth(), MaterialTheme.shapes.medium, MaterialTheme.colorScheme.surfaceContainerHigh) {
		SelectionContainer { Text(command, Modifier.padding(16.dp, 12.dp), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
	}
	FilledTonalButton(
		{ scope.launch { clipboard.setClipEntry(ClipData.newPlainText(null, command).toClipEntry()) } }, ButtonDefaults.shapes(), Modifier.align(Alignment.End),
	) { Text(stringResource(R.string.copy)) }
	Text(stringResource(R.string.access_root), style = MaterialTheme.typography.titleMedium)
	if (refused) Text(stringResource(R.string.access_refused), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
	Button({ scope.launch { refused = !store.allow() } }, ButtonDefaults.shapes(), Modifier.align(Alignment.End)) { Text(stringResource(R.string.access_grant)) }
}
