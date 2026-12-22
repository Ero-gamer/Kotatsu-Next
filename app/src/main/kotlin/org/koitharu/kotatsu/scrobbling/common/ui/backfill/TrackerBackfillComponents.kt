package org.koitharu.kotatsu.scrobbling.common.ui.backfill

import android.graphics.drawable.BitmapDrawable
import androidx.appcompat.content.res.AppCompatResources
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.ui.compose.ExpressiveCard
import org.koitharu.kotatsu.core.ui.compose.ExpressiveEmptyCard
import org.koitharu.kotatsu.core.ui.compose.isExpressiveDark
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblerService
import org.koitharu.kotatsu.stats.ui.compose.StatsHue
import org.koitharu.kotatsu.stats.ui.compose.StatsMotion
import kotlin.coroutines.cancellation.CancellationException

/**
 * Labels that have no string resource yet; kept together so they can move to strings.xml in one go.
 */
internal object TrackerUiText {

    const val AUTO_MATCHED = "Auto-matched"
    const val NEEDS_MANUAL = "Needs a manual match"
    const val CHANGE = "Change"
    const val PICK_MATCH = "Pick match"
    const val CHANGE_MATCH = "Change match"
    const val PICK_SOURCE = "Pick source"
    const val CHANGE_SOURCE = "Change source"
    const val LINKED = "Linked"
    const val IMPORTED = "Imported"
    const val BEST_MATCH = "Best match"
    const val RESCAN = "Scan again"
    const val STEP_PICK = "Pick"
    const val STEP_SOURCES = "Sources"
    const val ADD_TO = "Add to"
    const val NO_TRACKER_MATCH = "No confident match was found on the tracker."
    const val NO_SOURCE_MATCH = "No match on your sources yet."
    const val ALL_LINKED_TITLE = "Everything is linked"
    const val ALL_LINKED_SUMMARY = "Every series in your library is already linked to this tracker or was skipped."
    const val NOTHING_TO_IMPORT = "Nothing to import with these filters."

    fun scanning(done: Int, total: Int) =
        if (total > 0) "Scanning your library · $done / $total" else "Scanning your library…"

    fun linking(done: Int, total: Int) = "Linking and syncing · $done / $total"

    fun matching(done: Int, total: Int) = "Finding sources · $done / $total"

    fun importing(done: Int, total: Int) = "Importing · $done / $total"

    fun linkedSummary(count: Int) = "$count series linked"

    fun importedSummary(count: Int) = "$count series imported"

    fun matchToSources(count: Int) = "Match $count series to sources"
}

/** A family's accent as text or icon colour on the app's surfaces: vivid in light, pastel in dark. */
@Composable
internal fun trackerAccent(hue: StatsHue): Color = when {
    isExpressiveDark() -> Color(hue.pastel)
    // Marigold's vivid tone is too light to read on a light surface; its deep tone is not.
    Color(hue.vivid).luminance() > 0.4f -> Color(hue.deep)
    else -> Color(hue.vivid)
}

/** One chip per connected tracker, shown only when there is more than one to choose from. */
@Composable
internal fun TrackerServiceChips(
    services: List<ScrobblerService>,
    selected: ScrobblerService?,
    enabled: Boolean,
    onSelect: (ScrobblerService) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (service in services) {
            FilterChip(
                selected = service == selected,
                onClick = { onSelect(service) },
                enabled = enabled,
                shape = CircleShape,
                label = { Text(stringResource(service.titleResId), maxLines = 1) },
                leadingIcon = { TrackerServiceIcon(service, Modifier.size(FilterChipDefaults.IconSize)) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
        }
    }
}

/**
 * The tracker's logo. Most are vectors and take the surrounding content colour; Shikimori's is a
 * bitmap (which painterResource cannot read from its XML wrapper), so it is drawn as it is.
 */
@Composable
internal fun TrackerServiceIcon(
    service: ScrobblerService,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    val context = LocalContext.current
    val bitmap: ImageBitmap? = remember(service.iconResId) {
        (AppCompatResources.getDrawable(context, service.iconResId) as? BitmapDrawable)?.bitmap?.asImageBitmap()
    }
    if (bitmap != null) {
        // A monochrome glyph tinted by its XML wrapper, so it takes the content colour as the vectors do.
        Icon(bitmap = bitmap, contentDescription = null, modifier = modifier, tint = tint)
    } else {
        Icon(painterResource(service.iconResId), contentDescription = null, modifier = modifier, tint = tint)
    }
}

/** Small logo + tracker name, used under matched tracker titles. */
@Composable
internal fun TrackerServiceLabel(service: ScrobblerService) {
    val cs = MaterialTheme.colorScheme
    Surface(shape = CircleShape, color = cs.secondaryContainer, contentColor = cs.onSecondaryContainer) {
        Row(
            Modifier.padding(start = 6.dp, end = 10.dp, top = 3.dp, bottom = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TrackerServiceIcon(service, Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
            Text(
                stringResource(service.titleResId),
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The downward arrow between a series and what it was matched to, centred under the cover. */
@Composable
internal fun TrackerMatchConnector() {
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier
            .width(52.dp)
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(shape = CircleShape, color = cs.primaryContainer, contentColor = cs.onPrimaryContainer) {
            Icon(
                Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                modifier = Modifier
                    .padding(2.dp)
                    .size(18.dp),
            )
        }
    }
}

/** "Chapter N" on a neutral tonal pill. */
@Composable
internal fun TrackerChapterBadge(chapter: Int) {
    val cs = MaterialTheme.colorScheme
    Surface(shape = CircleShape, color = cs.surfaceContainerHighest, contentColor = cs.onSurface) {
        Text(
            stringResource(R.string.chapter_number, chapter.toString()),
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
internal fun TrackerSectionHeader(title: String, count: Int, icon: ImageVector, hue: StatsHue) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, top = 12.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = trackerAccent(hue), modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = cs.onBackground,
            modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.width(8.dp))
        Surface(shape = CircleShape, color = Color(hue.pastel), contentColor = Color(hue.onPastel)) {
            Text(
                count.toString(),
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
            )
        }
    }
}

/** Status line and a determinate bar (indeterminate until the total is known). */
@Composable
internal fun TrackerProgressCard(label: String, completed: Int, total: Int) {
    val cs = MaterialTheme.colorScheme
    val fraction = if (total > 0) (completed.toFloat() / total).coerceIn(0f, 1f) else 0f
    val animated by animateFloatAsState(fraction, StatsMotion.slowEffects(), label = "progress")
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = cs.primaryContainer,
        contentColor = cs.onPrimaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(10.dp))
            if (total > 0) {
                LinearProgressIndicator(
                    progress = { animated },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp),
                    color = cs.primary,
                    trackColor = cs.surfaceContainerHighest,
                    strokeCap = StrokeCap.Round,
                )
            } else {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp),
                    color = cs.primary,
                    trackColor = cs.surfaceContainerHighest,
                    strokeCap = StrokeCap.Round,
                )
            }
        }
    }
}

@Composable
internal fun TrackerSuccessBanner(text: String) {
    val hue = StatsHue.EMERALD
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color(hue.pastel),
        contentColor = Color(hue.onPastel),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(12.dp))
            Text(text, style = MaterialTheme.typography.titleMedium)
        }
    }
}

/** Centred message for a whole screen with nothing to show (no tracker connected). */
@Composable
internal fun TrackerEmptyState(title: String, summary: String, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        ExpressiveEmptyCard(title = title, summary = summary, iconPainterRes = R.drawable.ic_sync)
    }
}

/** The sticky action at the bottom: one full-width pill above the navigation bar. */
@Composable
internal fun TrackerBottomBar(text: String, enabled: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.surfaceContainer, contentColor = cs.onSurface) {
        Column {
            HorizontalDivider(color = cs.outlineVariant)
            Box(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Button(
                    onClick = onClick,
                    enabled = enabled,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp),
                ) {
                    Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, maxLines = 2)
                }
            }
        }
    }
}

/** Search field shaped as a pill, searching on the keyboard's action and on the trailing button. */
@Composable
internal fun TrackerSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    isSearching: Boolean,
    modifier: Modifier = Modifier,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        shape = CircleShape,
        placeholder = { Text(stringResource(R.string.search), maxLines = 1) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = {
            if (isSearching) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
            } else {
                IconButton(
                    onClick = {
                        keyboard?.hide()
                        onSearch()
                    },
                    enabled = query.isNotBlank(),
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = stringResource(R.string.search),
                    )
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(
            onSearch = {
                keyboard?.hide()
                onSearch()
            },
        ),
    )
}

private data class PickerSearch(val query: String, val seq: Int)

private const val PICKER_DEBOUNCE_MS = 700L

private const val PICKER_MIN_QUERY = 2

/**
 * A modal sheet to pick one item by hand: prefilled with [initialItems], searching as the query is
 * typed (debounced) or on the search action. Picking hides the sheet, then reports the choice.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> TrackerPickerSheet(
    title: String,
    subtitle: String?,
    initialQuery: String,
    initialItems: List<T>,
    itemKey: (T) -> Any,
    search: suspend (String) -> List<T>,
    onPick: (T) -> Unit,
    onDismiss: () -> Unit,
    itemContent: @Composable (T) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    var edited by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf(initialItems.distinctBy(itemKey)) }
    var isSearching by remember { mutableStateOf(false) }
    var request by remember {
        // With no suggestions to start from, search for the title straight away.
        // After rotation the edited query is restored: search for it again rather than show stale suggestions.
        val q = query.trim()
        mutableStateOf(
            if (q.isNotEmpty() && (initialItems.isEmpty() || q != initialQuery.trim())) PickerSearch(q, 0) else null,
        )
    }

    fun submit(q: String) {
        if (q.isNotEmpty()) {
            request = PickerSearch(q, (request?.seq ?: 0) + 1)
        }
    }

    LaunchedEffect(query, edited) {
        if (!edited) return@LaunchedEffect
        val q = query.trim()
        if (q.length < PICKER_MIN_QUERY || q == request?.query) return@LaunchedEffect
        delay(PICKER_DEBOUNCE_MS)
        // The search action may have sent this query while we waited.
        if (q != request?.query) submit(q)
    }
    LaunchedEffect(request) {
        val r = request ?: return@LaunchedEffect
        isSearching = true
        try {
            results = search(r.query).distinctBy(itemKey)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            results = emptyList()
        } finally {
            isSearching = false
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = cs.surfaceContainerLow,
        contentColor = cs.onSurface,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding(),
        ) {
            Column(Modifier.padding(horizontal = 24.dp)) {
                Text(title, style = MaterialTheme.typography.headlineSmall)
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(16.dp))
                TrackerSearchField(
                    query = query,
                    onQueryChange = {
                        query = it
                        edited = true
                    },
                    onSearch = { submit(query.trim()) },
                    isSearching = isSearching,
                )
            }
            Spacer(Modifier.height(12.dp))
            if (results.isEmpty() && !isSearching) {
                Text(
                    stringResource(R.string.nothing_found),
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 32.dp),
                )
            }
            LazyColumn(
                modifier = Modifier.weight(1f, fill = false),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(results, key = itemKey) { item ->
                    ExpressiveCard(
                        Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .clickable {
                                scope.launch { sheetState.hide() }.invokeOnCompletion { onPick(item) }
                            },
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) { itemContent(item) }
                            Icon(
                                Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = cs.onSurfaceVariant,
                                modifier = Modifier.padding(start = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
