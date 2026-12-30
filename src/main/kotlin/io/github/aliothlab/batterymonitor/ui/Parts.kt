// SPDX-License-Identifier: GPL-2.0-or-later
package io.github.aliothlab.batterymonitor.ui

import android.graphics.Bitmap
import android.os.Process
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtMost
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.core.graphics.drawable.toBitmap
import io.github.aliothlab.batterymonitor.R
import io.github.aliothlab.batterymonitor.core.PER_USER
import io.github.aliothlab.batterymonitor.data.AppInfo
import io.github.aliothlab.batterymonitor.data.Catalog
import io.github.aliothlab.batterymonitor.data.isApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Longer lines are difficult to read on wide screens. */
private val MAX_WIDTH = 640.dp

/** On both sides of the content. */
val MARGIN = 16.dp

/** A page with [top] above a list. */
@Composable
fun TopPage(top: @Composable RowScope.() -> Unit, state: LazyListState = rememberLazyListState(), insets: WindowInsets = WindowInsets.safeDrawing, content: LazyListScope.() -> Unit) = Box(
	Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainer), Alignment.TopCenter,
) {
	LazyColumn(
		Modifier.fillMaxSize(), state,
		contentPadding = pagePadding(insets),
		verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
		horizontalAlignment = Alignment.CenterHorizontally,
	) {
		item(key = "top") { Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically, content = top) }
		content()
	}
	// The content would make the status bar illegible.
	Spacer(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = .9f)))
}

/** One of the main pages with its [title]. The navigation bar is below it. */
@Composable
fun TabPage(@StringRes title: Int, open: (Page) -> Unit, state: LazyListState = rememberLazyListState(), content: LazyListScope.() -> Unit) = TopPage(
	{
		Text(stringResource(title), Modifier.weight(1f).padding(start = 8.dp).semantics { heading() }, style = MaterialTheme.typography.headlineMediumEmphasized)
		RoundButton(R.drawable.info, stringResource(R.string.about)) { open(Page.About) }
	},
	state, WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal), content,
)

/** A page with a back button, a large title and a list. */
@Composable
fun ListPage(title: String, subtitle: String?, onBack: () -> Unit, icon: (@Composable () -> Unit)? = null, content: LazyListScope.() -> Unit) =
	TopPage({ RoundButton(R.drawable.arrow_back, stringResource(R.string.a11y_back), onBack) }) {
		item(key = "title") {
			Row(Modifier.fillMaxWidth().padding(8.dp, 8.dp, 8.dp, 18.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
				icon?.invoke()
				Column {
					Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLargeEmphasized)
					if (subtitle != null) Text(subtitle, Modifier.padding(top = 4.dp), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
				}
			}
		}
		content()
	}

/** System bars and margins that center the content on wide screens. */
@Composable
private fun pagePadding(all: WindowInsets): PaddingValues {
	val insets = all.asPaddingValues()
	val direction = LocalLayoutDirection.current
	val window = LocalWindowInfo.current.containerDpSize.width
	val content = (window - insets.calculateStartPadding(direction) - insets.calculateEndPadding(direction)).coerceAtMost(MAX_WIDTH) - MARGIN * 2
	val side = (window - content) / 2
	return PaddingValues(side, insets.calculateTopPadding(), side, insets.calculateBottomPadding() + 24.dp)
}

@Composable
fun RoundButton(@DrawableRes icon: Int, label: String, onClick: () -> Unit) = FilledTonalIconButton(
	onClick, IconButtonDefaults.shapes(),
	colors = IconButtonDefaults.filledTonalIconButtonColors(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurfaceVariant),
) { Icon(painterResource(icon), label) }

/** Title of a group of rows. */
@Composable
fun GroupLabel(text: String) = Text(
	text, Modifier.fillMaxWidth().padding(16.dp, 18.dp, 16.dp, 6.dp).semantics { heading() },
	MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium,
)

@Composable
fun Gap() = Spacer(Modifier.height(12.dp))

@Composable
private fun rowColors(): ListItemColors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceBright)

/** From this font scale, values are displayed below their names. */
const val LARGE = 1.3f

/** Any content in the style of a row. */
@Composable
fun Card(index: Int, count: Int, content: @Composable () -> Unit) = Surface(
	Modifier.fillMaxWidth(), ListItemDefaults.segmentedShapes(index, count).shape, MaterialTheme.colorScheme.surfaceBright,
) { Box(Modifier.padding(16.dp, 12.dp)) { content() } }

/** A row with a [value] at the end. */
@Composable
fun Row(
	index: Int,
	count: Int,
	title: String,
	value: String? = null,
	summary: String? = null,
	icon: (@Composable () -> Unit)? = null,
	onClick: (() -> Unit)? = null,
) {
	val shapes: ListItemShapes = ListItemDefaults.segmentedShapes(index, count)
	// With large text, there is not enough space next to the title.
	val below = LocalDensity.current.fontScale > LARGE
	val trailing: (@Composable () -> Unit)? = value?.takeIf { !below }?.let { { Text(it, style = MaterialTheme.typography.bodyMedium) } }
	val texts = listOfNotNull(value.takeIf { below }, summary)
	val supporting: (@Composable () -> Unit)? = if (texts.isEmpty()) null else ({ Column { for (text in texts) Text(text) } })
	if (onClick == null) SegmentedListItem(shapes, colors = rowColors(), leadingContent = icon, trailingContent = trailing, supportingContent = supporting) { Text(title) }
	else SegmentedListItem(onClick, shapes, colors = rowColors(), leadingContent = icon, trailingContent = trailing, supportingContent = supporting) { Text(title) }
}

/** A [value] with its [name], and optionally a [detail]. */
class Fact(val name: String, val value: String, val detail: String? = null)

/** The facts in two columns, or in one if the text is large. */
@Composable
fun Facts(facts: List<Fact>) = Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
	for (row in facts.chunked(if (LocalDensity.current.fontScale > LARGE) 1 else 2)) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) {
		for (fact in row) Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
			Text(fact.name, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
			Text(fact.value, style = MaterialTheme.typography.titleLargeEmphasized)
			if (fact.detail != null) Text(fact.detail, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
		}
	}
}

/** A message in the place of the content, with an optional button. */
@Composable
fun Message(text: String, action: String? = null, onClick: () -> Unit = {}) = Column(
	Modifier.fillMaxWidth().padding(24.dp, 72.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally,
) {
	Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
	if (action != null) Button(onClick, ButtonDefaults.shapes()) { Text(action) }
}

/** An icon at the start of a row that has the same width as an [AppIcon]. */
@Composable
fun ListIcon(@DrawableRes icon: Int) = Box(Modifier.size(40.dp), Alignment.Center) { Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }

/** Cache of app icons in the size in which they are displayed. */
class Icons(private val catalog: Catalog) {
	private val cache = LruCache<Pair<String, Int>, ImageBitmap>(200)

	fun cached(name: String, size: Int): ImageBitmap? = cache[name to size]

	suspend fun load(name: String, size: Int): ImageBitmap? = withContext(Dispatchers.IO) {
		runCatching { catalog.icon(name).toBitmap(size, size, Bitmap.Config.ARGB_8888).asImageBitmap() }.getOrNull()
	}?.also { cache.put(name to size, it) }
}

val LocalIcons = compositionLocalOf<Icons> { error("no icons") }

@Composable
fun AppIcon(app: AppInfo, size: Dp = 40.dp) = AppIcon(
	app.packageName, size,
	when {
		isApp(app.uid) -> R.drawable.apps
		app.uid % PER_USER == Process.SYSTEM_UID -> R.drawable.settings
		else -> R.drawable.memory
	},
)

/** The icon of the app with the [packageName], or [other] if it is null. */
@Composable
fun AppIcon(packageName: String?, size: Dp = 40.dp, @DrawableRes other: Int = R.drawable.memory) {
	val icons = LocalIcons.current
	val pixels = with(LocalDensity.current) { size.roundToPx() }
	// Reset when the row is reused for another app.
	val icon by key(packageName, pixels) { produceState(packageName?.let { icons.cached(it, pixels) }) { if (value == null && packageName != null) value = icons.load(packageName, pixels) } }
	Box(Modifier.size(size), Alignment.Center) {
		icon?.let { Image(it, null) }
		if (packageName == null) ListIcon(other)
	}
}

/** Extends the content by [margin] on both sides. */
fun Modifier.bleed(margin: Dp) = layout { measurable, constraints ->
	val extra = margin.roundToPx()
	val placeable = measurable.measure(constraints.offset(horizontal = 2 * extra))
	layout(placeable.width - 2 * extra, placeable.height) { placeable.place(-extra, 0) }
}

/** A bar that is filled by [parts], each a share of its width with a color. */
@Composable
fun Meter(parts: List<Pair<Float, Color>>, modifier: Modifier) {
	val shown = parts.map { (part, _) -> animateFloatAsState(part.coerceIn(0f, 1f), MaterialTheme.motionScheme.slowSpatialSpec()) }
	val track = MaterialTheme.colorScheme.surfaceContainerHighest
	Spacer(
		modifier.fillMaxWidth().height(12.dp).drawBehind {
			val radius = CornerRadius(size.height / 2)
			drawRoundRect(track, cornerRadius = radius)
			// One part ends round like the bar. Several are divided by straight lines, as small ones would become circles.
			if (parts.size == 1) return@drawBehind drawRoundRect(parts[0].second, size = Size((size.width * shown[0].value).coerceAtLeast(size.height), size.height), cornerRadius = radius)
			clipPath(Path().apply { addRoundRect(RoundRect(size.toRect(), radius)) }) {
				var start = 0f
				parts.forEachIndexed { i, (_, color) ->
					val end = start + size.width * shown[i].value
					drawRect(color, Offset(start, 0f), Size((end - start - if (i == parts.lastIndex) 0f else 2.dp.toPx()).coerceAtLeast(0f), size.height))
					start = end
				}
			}
		},
	)
}
