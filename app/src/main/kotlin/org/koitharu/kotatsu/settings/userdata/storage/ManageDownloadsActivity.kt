package org.koitharu.kotatsu.settings.userdata.storage

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.text.format.DateUtils
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.EntryPointAccessors
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.ui.BaseActivityEntryPoint
import org.koitharu.kotatsu.core.ui.compose.ExpressiveCenteredLoading
import org.koitharu.kotatsu.core.ui.compose.ExpressiveCover
import org.koitharu.kotatsu.core.ui.compose.ExpressiveEmptyCard
import org.koitharu.kotatsu.core.ui.compose.ExpressiveHuePill
import org.koitharu.kotatsu.core.ui.compose.ExpressiveScreenSurface
import org.koitharu.kotatsu.core.ui.compose.ExpressiveTopBar
import org.koitharu.kotatsu.core.ui.compose.isExpressiveDark
import org.koitharu.kotatsu.core.util.FileSize
import org.koitharu.kotatsu.parsers.model.MangaSource
import org.koitharu.kotatsu.settings.userdata.storage.ManageDownloadsViewModel.ChapterRowUi
import org.koitharu.kotatsu.settings.userdata.storage.ManageDownloadsViewModel.DownloadedItemUi
import org.koitharu.kotatsu.settings.userdata.storage.ManageDownloadsViewModel.PartsSheetState
import org.koitharu.kotatsu.settings.userdata.storage.ManageDownloadsViewModel.SortMode
import org.koitharu.kotatsu.settings.userdata.storage.ManageDownloadsViewModel.StatusMessage
import org.koitharu.kotatsu.settings.userdata.storage.ManageDownloadsViewModel.UiState
import org.koitharu.kotatsu.stats.ui.compose.LocalStatsCovers
import org.koitharu.kotatsu.stats.ui.compose.StatsCovers
import org.koitharu.kotatsu.stats.ui.compose.StatsHue
import org.koitharu.kotatsu.stats.ui.compose.StatsMotion
import org.koitharu.kotatsu.stats.ui.compose.StatsTheme
import java.text.DecimalFormat
import javax.inject.Inject
import android.graphics.Color as AndroidColor

@AndroidEntryPoint
class ManageDownloadsActivity : AppCompatActivity() {

    private val viewModel: ManageDownloadsViewModel by viewModels()

    @Inject
    lateinit var imageLoader: ImageLoader

    override fun attachBaseContext(newBase: Context) {
        val settings = EntryPointAccessors.fromApplication<BaseActivityEntryPoint>(newBase.applicationContext).settings
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            AppCompatDelegate.setApplicationLocales(settings.appLocales)
        }
        super.attachBaseContext(newBase)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val settings = EntryPointAccessors.fromApplication<BaseActivityEntryPoint>(applicationContext).settings
        setTheme(settings.colorScheme.styleResId)
        if (settings.isAmoledTheme) {
            setTheme(R.style.ThemeOverlay_Kotatsu_Amoled)
        }
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        setContent {
            val state by viewModel.uiState.collectAsState()
            val covers = remember(imageLoader) { StatsCovers(applicationContext, imageLoader) }
            CompositionLocalProvider(LocalStatsCovers provides covers) {
                StatsTheme {
                    ExpressiveScreenSurface {
                        ManageDownloadsScreen(
                            state = state,
                            actions = ManageDownloadsActions(
                                onBack = { finish() },
                                onSortChange = viewModel::setSortMode,
                                onSearchChange = viewModel::setSearchQuery,
                                onToggleSelect = viewModel::toggleSelect,
                                onSelectAllVisible = viewModel::selectAllVisible,
                                onClearSelection = viewModel::clearSelection,
                                onDeleteItems = viewModel::deleteItems,
                                onCleanReadChapters = viewModel::cleanReadChapters,
                                onOpenParts = viewModel::openItemParts,
                                onDismissParts = viewModel::dismissPartsSheet,
                                onTogglePart = viewModel::toggleChapterSelected,
                                onSelectReadParts = viewModel::selectReadChaptersInSheet,
                                onSelectOldestHalfParts = viewModel::selectOldestHalfInSheet,
                                onSelectAllParts = viewModel::selectAllInSheet,
                                onDeleteSelectedParts = viewModel::deleteSelectedChaptersInSheet,
                                onDeleteSheetItem = viewModel::deleteSheetItem,
                                onClearStatusMessage = viewModel::clearStatusMessage,
                            ),
                        )
                    }
                }
            }
        }
    }

    companion object {
        fun newIntent(context: Context): Intent = Intent(context, ManageDownloadsActivity::class.java)
    }
}

/** Everything the screen can ask the view model to do, gathered so the composables take one parameter. */
private class ManageDownloadsActions(
    val onBack: () -> Unit,
    val onSortChange: (SortMode) -> Unit,
    val onSearchChange: (String) -> Unit,
    val onToggleSelect: (String) -> Unit,
    val onSelectAllVisible: (Boolean) -> Unit,
    val onClearSelection: () -> Unit,
    val onDeleteItems: (Set<String>) -> Unit,
    val onCleanReadChapters: () -> Unit,
    val onOpenParts: (String) -> Unit,
    val onDismissParts: () -> Unit,
    val onTogglePart: (Long) -> Unit,
    val onSelectReadParts: () -> Unit,
    val onSelectOldestHalfParts: () -> Unit,
    val onSelectAllParts: (Boolean) -> Unit,
    val onDeleteSelectedParts: () -> Unit,
    val onDeleteSheetItem: () -> Unit,
    val onClearStatusMessage: () -> Unit,
)

/** A deletion waiting for the user's word. The ids are fixed when asked, so a refresh can't widen it. */
private sealed interface ConfirmDialogState {

    /** One item; [fromSheet] when asked from its sheet, which then closes with the deletion. */
    data class SingleItem(
        val itemKey: String,
        val title: String,
        val bytes: Long,
        val fromSheet: Boolean,
    ) : ConfirmDialogState

    /** Several items; [isEverything] when they are all the downloads, with no search. */
    data class Group(
        val keys: Set<String>,
        val bytes: Long,
        val isEverything: Boolean,
    ) : ConfirmDialogState
}

// region Screen

@Composable
private fun ManageDownloadsScreen(
    state: UiState,
    actions: ManageDownloadsActions,
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var confirmDialog by remember { mutableStateOf<ConfirmDialogState?>(null) }
    val selectedItems = remember(state.items) { state.selectedItems }
    val selectionActive = selectedItems.isNotEmpty()

    LaunchedEffect(state.statusMessage) {
        val message = state.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message.format(context))
        actions.onClearStatusMessage()
    }

    BackHandler(enabled = selectionActive && state.partsSheet == null) {
        actions.onClearSelection()
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        ) {
            ExpressiveTopBar(
                title = stringResource(R.string.manage_downloaded_content),
                onBack = actions.onBack,
            )
            // Reserved even when idle, so the list doesn't jump when work starts.
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .padding(horizontal = 24.dp),
            ) {
                if (state.isWorking) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.primaryContainer,
                        strokeCap = StrokeCap.Round,
                    )
                }
            }

            when {
                state.isLoading -> ExpressiveCenteredLoading(label = stringResource(R.string.manage_downloads_scanning))

                state.items.isEmpty() -> Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    ExpressiveEmptyCard(
                        title = stringResource(R.string.manage_downloads_empty_title),
                        summary = stringResource(R.string.manage_downloads_empty_summary),
                        iconPainterRes = R.drawable.ic_download,
                    )
                }

                else -> DownloadsList(
                    state = state,
                    selectionActive = selectionActive,
                    actions = actions,
                    onAskDelete = { confirmDialog = it },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Snackbars float above the selection bar, both above the navigation bar.
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SnackbarHost(snackbarHostState) { data ->
                Snackbar(snackbarData = data, shape = RoundedCornerShape(16.dp))
            }
            AnimatedVisibility(
                visible = selectionActive && !state.isLoading,
                enter = slideInVertically(StatsMotion.spatial()) { it } + fadeIn(StatsMotion.effects()),
                exit = slideOutVertically(StatsMotion.spatial()) { it } + fadeOut(StatsMotion.effects()),
            ) {
                SelectionBar(
                    count = selectedItems.size,
                    bytes = state.selectedBytes,
                    enabled = !state.isWorking,
                    onClear = actions.onClearSelection,
                    onDelete = {
                        confirmDialog = ConfirmDialogState.Group(
                            keys = selectedItems.mapTo(HashSet()) { it.key },
                            bytes = state.selectedBytes,
                            isEverything = false,
                        )
                    },
                )
            }
        }
    }

    val sheet = state.partsSheet
    if (sheet != null) {
        val sheetItem = state.items.firstOrNull { it.key == sheet.itemKey }
        DownloadedPartsSheet(
            sheet = sheet,
            source = sheetItem?.localManga?.manga?.source,
            actions = actions,
            onAskDeleteWhole = {
                confirmDialog = ConfirmDialogState.SingleItem(
                    itemKey = sheet.itemKey,
                    title = sheet.title,
                    bytes = sheet.sizeBytes,
                    fromSheet = true,
                )
            },
        )
    }

    confirmDialog?.let { dialog ->
        ConfirmDeleteDialog(
            dialog = dialog,
            onDismiss = { confirmDialog = null },
            onConfirm = {
                confirmDialog = null
                when (dialog) {
                    is ConfirmDialogState.SingleItem -> if (dialog.fromSheet) {
                        actions.onDeleteSheetItem()
                    } else {
                        actions.onDeleteItems(setOf(dialog.itemKey))
                    }

                    is ConfirmDialogState.Group -> actions.onDeleteItems(dialog.keys)
                }
            },
        )
    }
}

@Composable
private fun DownloadsList(
    state: UiState,
    selectionActive: Boolean,
    actions: ManageDownloadsActions,
    onAskDelete: (ConfirmDialogState) -> Unit,
    modifier: Modifier = Modifier,
) {
    val visible = remember(state.items, state.searchQuery, state.sortMode) { state.visibleItems }
    val allVisibleSelected = visible.isNotEmpty() && visible.all { it.isSelected }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomPadding by animateDpAsState(
        targetValue = navBottom + if (selectionActive) 112.dp else 24.dp,
        animationSpec = StatsMotion.spatial(),
        label = "listBottom",
    )

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "hero", contentType = "hero") {
            StorageHeroCard(
                state = state,
                onCleanReadChapters = actions.onCleanReadChapters,
                onDeleteAll = {
                    if (visible.isNotEmpty()) {
                        onAskDelete(
                            ConfirmDialogState.Group(
                                keys = visible.mapTo(HashSet()) { it.key },
                                bytes = visible.sumOf { it.sizeBytes },
                                isEverything = state.searchQuery.isBlank(),
                            ),
                        )
                    }
                },
                deleteAllEnabled = visible.isNotEmpty(),
            )
        }

        item(key = "controls", contentType = "controls") {
            Column(
                Modifier.padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.items.size > 4) {
                    DownloadsSearchField(query = state.searchQuery, onQueryChange = actions.onSearchChange)
                }
                SortChipsRow(selected = state.sortMode, onSelect = actions.onSortChange)
            }
        }

        item(key = "header", contentType = "header") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = pluralStringResource(R.plurals.manage_downloads_item_count, visible.size, visible.size),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = { actions.onSelectAllVisible(!allVisibleSelected) },
                    enabled = !state.isWorking && visible.isNotEmpty(),
                ) {
                    Text(
                        stringResource(
                            if (allVisibleSelected) {
                                R.string.manage_downloads_deselect_all
                            } else {
                                R.string.manage_downloads_select_all
                            },
                        ),
                    )
                }
            }
        }

        if (visible.isEmpty()) {
            item(key = "no-match", contentType = "no-match") {
                NoMatchCard(
                    onShowEverything = { actions.onSearchChange("") },
                )
            }
        } else {
            items(visible, key = { it.key }, contentType = { "item" }) { item ->
                DownloadRow(
                    item = item,
                    selectionActive = selectionActive,
                    enabled = !state.isWorking,
                    onOpen = { actions.onOpenParts(item.key) },
                    onToggleSelect = { actions.onToggleSelect(item.key) },
                    onDelete = {
                        onAskDelete(
                            ConfirmDialogState.SingleItem(
                                itemKey = item.key,
                                title = item.title,
                                bytes = item.sizeBytes,
                                fromSheet = false,
                            ),
                        )
                    },
                    modifier = Modifier.animateItem(
                        fadeInSpec = StatsMotion.effects(),
                        placementSpec = StatsMotion.spatial(),
                        fadeOutSpec = StatsMotion.effects(),
                    ),
                )
            }
        }
    }
}

// endregion

// region Hero

/** Total size as a big figure and the two bulk actions. */
@Composable
private fun StorageHeroCard(
    state: UiState,
    onCleanReadChapters: () -> Unit,
    onDeleteAll: () -> Unit,
    deleteAllEnabled: Boolean,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = cs.primaryContainer,
        contentColor = cs.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(40.dp)
                        .background(cs.onPrimaryContainer.copy(alpha = 0.1f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.ic_storage),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.manage_downloads_hero_label),
                    style = MaterialTheme.typography.titleSmall,
                    color = cs.onPrimaryContainer.copy(alpha = 0.86f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(18.dp))
            HeroSize(bytes = state.totalBytes)
            Text(
                text = pluralStringResource(R.plurals.manage_downloads_item_count, state.items.size, state.items.size),
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onPrimaryContainer.copy(alpha = 0.8f),
            )
            Spacer(Modifier.height(20.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (state.hasCleanableItems) {
                    Button(
                        onClick = onCleanReadChapters,
                        enabled = !state.isWorking,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = cs.primary, contentColor = cs.onPrimary),
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp),
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_clear_all),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.manage_downloads_clean_read),
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        val readTotal = state.readChapterTotal
                        if (readTotal > 0) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = readTotal.toString(),
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                maxLines = 1,
                                modifier = Modifier
                                    .background(cs.onPrimary.copy(alpha = 0.2f), CircleShape)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                FilledTonalButton(
                    onClick = onDeleteAll,
                    enabled = !state.isWorking && deleteAllEnabled,
                    shape = CircleShape,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = cs.errorContainer,
                        contentColor = cs.onErrorContainer,
                    ),
                    contentPadding = PaddingValues(start = 14.dp, end = 18.dp, top = 10.dp, bottom = 10.dp),
                    modifier = Modifier
                        .then(if (state.hasCleanableItems) Modifier.weight(1f) else Modifier.fillMaxWidth())
                        .heightIn(min = 52.dp),
                ) {
                    Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.manage_downloads_delete_all),
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** "4.2 GB" as a large, tabular figure with a smaller unit; rolls to the new value when space is freed. */
@Composable
private fun HeroSize(bytes: Long) {
    val context = LocalContext.current
    val text = remember(bytes) { FileSize.BYTES.format(context, bytes) }
    val split = text.lastIndexOf(' ')
    val number = if (split > 0) text.substring(0, split) else text
    val unit = if (split > 0) text.substring(split + 1) else ""
    AnimatedContent(
        targetState = number to unit,
        transitionSpec = {
            (slideInVertically(StatsMotion.spatial()) { it / 2 } + fadeIn(StatsMotion.effects()))
                .togetherWith(slideOutVertically(StatsMotion.spatial()) { -it / 2 } + fadeOut(StatsMotion.effects()))
                .using(SizeTransform(clip = false))
        },
        label = "heroSize",
    ) { (n, u) ->
        Row {
            Text(
                text = n,
                style = MaterialTheme.typography.displayMedium.copy(fontFeatureSettings = "tnum"),
                maxLines = 1,
                modifier = Modifier.alignByBaseline(),
            )
            if (u.isNotEmpty()) {
                Spacer(Modifier.width(6.dp))
                Text(
                    text = u,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                    maxLines = 1,
                    modifier = Modifier.alignByBaseline(),
                )
            }
        }
    }
}

// endregion

// region Controls

@Composable
private fun DownloadsSearchField(query: String, onQueryChange: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    TextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        shape = CircleShape,
        placeholder = { Text(stringResource(R.string.manage_downloads_search_hint), maxLines = 1) },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = {
            AnimatedVisibility(
                visible = query.isNotEmpty(),
                enter = scaleIn(StatsMotion.fastSpatial()) + fadeIn(StatsMotion.effects()),
                exit = scaleOut(StatsMotion.effects()) + fadeOut(StatsMotion.effects()),
            ) {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.clear))
                }
            }
        },
        colors = TextFieldDefaults.colors(
            focusedContainerColor = cs.surfaceContainerHigh,
            unfocusedContainerColor = cs.surfaceContainerHigh,
            disabledContainerColor = cs.surfaceContainerHigh,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
        ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun SortChipsRow(selected: SortMode, onSelect: (SortMode) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_sort_desc),
            contentDescription = stringResource(R.string.sort_order),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(start = 4.dp, end = 2.dp)
                .size(20.dp),
        )
        SortMode.entries.forEach { mode ->
            ToggleChip(
                label = stringResource(
                    when (mode) {
                        SortMode.OLDEST -> R.string.manage_downloads_sort_oldest
                        SortMode.LARGEST -> R.string.manage_downloads_sort_largest
                        SortMode.NEWEST -> R.string.newest
                        SortMode.TITLE -> R.string.manage_downloads_sort_title
                    },
                ),
                selected = mode == selected,
                onClick = { onSelect(mode) },
            )
        }
    }
}

/** A squarish chip that turns tonal and gains a check when on (the Bento screen's chip). */
@Composable
private fun ToggleChip(label: String, selected: Boolean, onClick: () -> Unit, enabled: Boolean = true) {
    val cs = MaterialTheme.colorScheme
    val container by animateColorAsState(
        targetValue = if (selected) cs.secondaryContainer else Color.Transparent,
        animationSpec = StatsMotion.effects(),
        label = "chipContainer",
    )
    Surface(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        color = container,
        contentColor = if (selected) cs.onSecondaryContainer else cs.onSurfaceVariant,
        border = if (selected) null else BorderStroke(1.dp, cs.outlineVariant),
    ) {
        Row(
            Modifier
                .height(36.dp)
                .padding(start = 12.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedVisibility(
                visible = selected,
                enter = expandHorizontally(StatsMotion.fastSpatial()) + fadeIn(StatsMotion.effects()),
                exit = shrinkHorizontally(StatsMotion.effects()) + fadeOut(StatsMotion.effects()),
            ) {
                Row {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                }
            }
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

@Composable
private fun NoMatchCard(onShowEverything: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = cs.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .size(56.dp)
                    .background(cs.secondaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = null,
                    tint = cs.onSecondaryContainer,
                    modifier = Modifier.size(26.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.manage_downloads_no_match_title),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.manage_downloads_no_match_summary),
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(14.dp))
            FilledTonalButton(onClick = onShowEverything, shape = CircleShape) {
                Text(stringResource(R.string.manage_downloads_show_everything))
            }
        }
    }
}

// endregion

// region Rows

/**
 * One download: cover, title, what it is and how much of it is read, its size and age. Tapping opens
 * its sheet (or toggles it while selecting); a long press starts selecting.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DownloadRow(
    item: DownloadedItemUi,
    selectionActive: Boolean,
    enabled: Boolean,
    onOpen: () -> Unit,
    onToggleSelect: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val dark = isExpressiveDark()
    val selected = item.isSelected
    val container by animateColorAsState(
        targetValue = if (selected) cs.secondaryContainer else cs.surfaceContainer,
        animationSpec = StatsMotion.effects(),
        label = "rowContainer",
    )
    // The selected card softens into a rounder shape, the Expressive way of saying "picked".
    val corner by animateDpAsState(
        targetValue = if (selected) 32.dp else 20.dp,
        animationSpec = StatsMotion.fastSpatial(),
        label = "rowCorner",
    )
    val shape = RoundedCornerShape(corner.coerceAtLeast(0.dp))
    val openLabel = stringResource(R.string.manage_downloads_manage_chapters)
    val selectLabel = stringResource(R.string.manage_downloads_select)

    Surface(
        shape = shape,
        color = container,
        contentColor = if (selected) cs.onSecondaryContainer else cs.onSurface,
        border = when {
            selected -> BorderStroke(2.dp, cs.primary)
            dark -> BorderStroke(1.dp, cs.outlineVariant)
            else -> null
        },
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier
                .clip(shape)
                .combinedClickable(
                    enabled = enabled,
                    onClickLabel = if (selectionActive) selectLabel else openLabel,
                    onLongClickLabel = selectLabel,
                    onLongClick = onToggleSelect,
                    onClick = if (selectionActive) onToggleSelect else onOpen,
                )
                .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ExpressiveCover(
                url = item.coverUrl,
                source = item.localManga.manga.source,
                title = item.title,
                width = 56.dp,
                height = 80.dp,
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                val summary = chaptersSummary(item)
                if (summary != null) {
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                SizeAndDate(bytes = item.sizeBytes, downloadedAt = item.downloadedAt)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                SelectionToggle(
                    selected = selected,
                    enabled = enabled,
                    description = stringResource(R.string.manage_downloads_select_item, item.title),
                    onToggle = onToggleSelect,
                )
                AnimatedVisibility(
                    visible = !selectionActive,
                    enter = fadeIn(StatsMotion.effects()) + scaleIn(StatsMotion.fastSpatial()),
                    exit = fadeOut(StatsMotion.effects()) + scaleOut(StatsMotion.effects()),
                ) {
                    IconButton(onClick = onDelete, enabled = enabled) {
                        Icon(
                            Icons.Rounded.Delete,
                            contentDescription = stringResource(R.string.manage_downloads_delete_item, item.title),
                            tint = cs.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/** "24 chapters · 5 read"; null when there is nothing to say. */
@Composable
private fun chaptersSummary(item: DownloadedItemUi): String? {
    if (item.chapterCount <= 0) return null
    val count = pluralStringResource(R.plurals.chapters, item.chapterCount, item.chapterCount)
    return if (item.readChapterCount > 0) {
        stringResource(R.string.manage_downloads_read_suffix, count, item.readChapterCount)
    } else {
        count
    }
}

@Composable
private fun SizeAndDate(bytes: Long, downloadedAt: Long) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val size = remember(bytes) { FileSize.BYTES.format(context, bytes) }
    val date = remember(downloadedAt) {
        if (downloadedAt > 0L) {
            DateUtils.getRelativeTimeSpanString(
                downloadedAt,
                System.currentTimeMillis(),
                DateUtils.DAY_IN_MILLIS,
                DateUtils.FORMAT_ABBREV_RELATIVE,
            ).toString()
        } else {
            null
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = size,
            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
            color = cs.primary,
            maxLines = 1,
        )
        if (date != null) {
            Box(
                Modifier
                    .padding(horizontal = 8.dp)
                    .size(3.dp)
                    .background(cs.onSurfaceVariant.copy(alpha = 0.6f), CircleShape),
            )
            Text(
                text = date,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** A round check with a 48dp target; fills with primary and pops its tick when on. */
@Composable
private fun SelectionToggle(
    selected: Boolean,
    enabled: Boolean,
    description: String,
    onToggle: () -> Unit,
) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .semantics { contentDescription = description }
            .toggleable(value = selected, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggle() }),
        contentAlignment = Alignment.Center,
    ) {
        SelectionMark(selected)
    }
}

@Composable
private fun SelectionMark(selected: Boolean) {
    val cs = MaterialTheme.colorScheme
    val fill by animateColorAsState(
        targetValue = if (selected) cs.primary else Color.Transparent,
        animationSpec = StatsMotion.effects(),
        label = "markFill",
    )
    val ring by animateColorAsState(
        targetValue = if (selected) cs.primary else cs.outline,
        animationSpec = StatsMotion.effects(),
        label = "markRing",
    )
    val tick by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = StatsMotion.bouncy(),
        label = "markTick",
    )
    Box(
        Modifier
            .size(24.dp)
            .background(fill, CircleShape)
            .border(2.dp, ring, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Rounded.Check,
            contentDescription = null,
            tint = cs.onPrimary,
            modifier = Modifier
                .size(16.dp)
                .graphicsLayer {
                    val s = tick.coerceAtLeast(0f)
                    scaleX = s
                    scaleY = s
                    alpha = tick.coerceIn(0f, 1f)
                },
        )
    }
}

// endregion

// region Selection bar

/** The floating bar while selecting: how many, exactly how much space they free, and delete. */
@Composable
private fun SelectionBar(
    count: Int,
    bytes: Long,
    enabled: Boolean,
    onClear: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val size = remember(bytes) { FileSize.BYTES.format(context, bytes) }
    Surface(
        shape = CircleShape,
        color = cs.primaryContainer,
        contentColor = cs.onPrimaryContainer,
        shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(start = 6.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClear, enabled = enabled) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.manage_downloads_clear_selection),
                )
            }
            Column(
                Modifier
                    .weight(1f)
                    .padding(start = 2.dp, end = 8.dp),
            ) {
                AnimatedContent(
                    targetState = count,
                    transitionSpec = {
                        val up = targetState > initialState
                        val enter = slideInVertically(StatsMotion.fastSpatial()) { if (up) it else -it } +
                            fadeIn(StatsMotion.effects())
                        val exit = slideOutVertically(StatsMotion.fastSpatial()) { if (up) -it else it } +
                            fadeOut(StatsMotion.effects())
                        enter.togetherWith(exit)
                    },
                    label = "selectedCount",
                ) { n ->
                    Text(
                        text = pluralStringResource(R.plurals.manage_downloads_selected_count, n, n),
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = stringResource(R.string.manage_downloads_to_free, size),
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = cs.onPrimaryContainer.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Button(
                onClick = onDelete,
                enabled = enabled,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = cs.error, contentColor = cs.onError),
                contentPadding = PaddingValues(start = 16.dp, end = 20.dp, top = 12.dp, bottom = 12.dp),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.delete), maxLines = 1)
            }
        }
    }
}

// endregion

// region Parts sheet

/**
 * The item's sheet: quick picks (read, oldest half, all), the list to fine-tune and one delete button
 * that says exactly what it will do.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DownloadedPartsSheet(
    sheet: PartsSheetState,
    source: MangaSource?,
    actions: ManageDownloadsActions,
    onAskDeleteWhole: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = actions.onDismissParts,
        sheetState = sheetState,
        containerColor = cs.surfaceContainerLow,
        contentColor = cs.onSurface,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            SheetHeader(sheet = sheet, source = source)
            Spacer(Modifier.height(18.dp))
            when {
                sheet.isLoading -> Box(
                    Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(strokeCap = StrokeCap.Round, trackColor = cs.primaryContainer)
                }

                sheet.chapters.isEmpty() -> {
                    SheetNote(
                        text = stringResource(R.string.manage_downloads_no_chapters),
                        iconRes = R.drawable.ic_storage,
                    )
                    SheetDeleteButton(
                        label = stringResource(R.string.manage_downloads_delete_entire_manga),
                        enabled = !sheet.isDeleting,
                        isDeleting = sheet.isDeleting,
                        onClick = onAskDeleteWhole,
                    )
                }

                else -> PartsPicker(sheet = sheet, actions = actions, onAskDeleteWhole = onAskDeleteWhole)
            }
        }
    }
}

@Composable
private fun SheetHeader(sheet: PartsSheetState, source: MangaSource?) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val size = remember(sheet.sizeBytes) { FileSize.BYTES.format(context, sheet.sizeBytes) }
    val countLabel = if (sheet.isLoading) {
        null
    } else {
        pluralStringResource(R.plurals.chapters, sheet.chapters.size, sheet.chapters.size)
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ExpressiveCover(url = sheet.coverUrl, source = source, title = sheet.title, width = 60.dp, height = 86.dp)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = sheet.title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            val meta = if (countLabel != null) {
                stringResource(R.string.download_summary_pattern, countLabel, size)
            } else {
                size
            }
            AnimatedContent(
                targetState = meta,
                transitionSpec = { fadeIn(StatsMotion.effects()).togetherWith(fadeOut(StatsMotion.effects())) },
                label = "sheetMeta",
            ) { text ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Emitted into the sheet's column, so the list can take the space left above the delete button. */
@Composable
private fun ColumnScope.PartsPicker(
    sheet: PartsSheetState,
    actions: ManageDownloadsActions,
    onAskDeleteWhole: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val readIds = remember(sheet.chapters) { sheet.chapters.filter { it.isRead }.mapTo(HashSet()) { it.id } }
    val halfIds = remember(sheet.chapters) {
        sheet.chapters.take((sheet.chapters.size / 2).coerceAtLeast(1)).mapTo(HashSet()) { it.id }
    }
    val enabled = !sheet.isDeleting

    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (readIds.isNotEmpty()) {
            ToggleChip(
                label = stringResource(R.string.manage_downloads_select_read),
                selected = sheet.selectedIds == readIds,
                enabled = enabled,
                onClick = actions.onSelectReadParts,
            )
        }
        if (sheet.chapters.size >= 2) {
            ToggleChip(
                label = stringResource(R.string.manage_downloads_oldest_half),
                selected = sheet.selectedIds == halfIds,
                enabled = enabled,
                onClick = actions.onSelectOldestHalfParts,
            )
        }
        ToggleChip(
            label = stringResource(
                if (sheet.isAllSelected) {
                    R.string.manage_downloads_deselect_all
                } else {
                    R.string.manage_downloads_select_all
                },
            ),
            selected = sheet.isAllSelected,
            enabled = enabled,
            onClick = { actions.onSelectAllParts(!sheet.isAllSelected) },
        )
    }
    Spacer(Modifier.height(10.dp))
    Text(
        text = stringResource(R.string.manage_downloads_selected_of, sheet.selectedIds.size, sheet.chapters.size),
        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
        color = cs.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 28.dp),
    )
    Spacer(Modifier.height(6.dp))

    LazyColumn(
        modifier = Modifier.weight(1f, fill = false),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items(sheet.chapters, key = { "${it.id}-${it.index}" }) { chapter ->
            PartRow(
                chapter = chapter,
                selected = chapter.id in sheet.selectedIds,
                enabled = enabled,
                onToggle = { actions.onTogglePart(chapter.id) },
            )
        }
    }

    val n = sheet.selectedIds.size
    val label = when {
        sheet.isDeleting -> stringResource(R.string.manage_downloads_deleting)
        n == 0 -> stringResource(R.string.manage_downloads_pick_chapters)
        sheet.isAllSelected -> stringResource(R.string.manage_downloads_delete_entire_manga)
        else -> pluralStringResource(R.plurals.manage_downloads_delete_chapters, n, n)
    }
    SheetDeleteButton(
        label = label,
        enabled = n > 0 && enabled,
        isDeleting = sheet.isDeleting,
        onClick = { if (sheet.isAllSelected) onAskDeleteWhole() else actions.onDeleteSelectedParts() },
    )
}

@Composable
private fun PartRow(
    chapter: ChapterRowUi,
    selected: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val container by animateColorAsState(
        targetValue = if (selected) cs.secondaryContainer else Color.Transparent,
        animationSpec = StatsMotion.effects(),
        label = "partContainer",
    )
    val title = chapter.title ?: stringResource(R.string.chapter_number, chapterNumberText(chapter))
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(container)
            .toggleable(value = selected, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SelectionMark(selected)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (selected) cs.onSecondaryContainer else cs.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val branch = chapter.branch
            if (!branch.isNullOrBlank()) {
                Text(
                    text = branch,
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (chapter.isRead) {
            Spacer(Modifier.width(8.dp))
            ExpressiveHuePill(text = stringResource(R.string.read), hue = StatsHue.EMERALD)
        }
    }
}

/** "12" or "12.5" in the user's locale; the position when the source gave no number. */
private fun chapterNumberText(chapter: ChapterRowUi): String = if (chapter.number > 0f) {
    DecimalFormat("#.##").format(chapter.number.toDouble())
} else {
    (chapter.index + 1).toString()
}

@Composable
private fun SheetNote(text: String, iconRes: Int) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier
            .padding(horizontal = 24.dp)
            .fillMaxWidth()
            .background(cs.surfaceContainerHigh, RoundedCornerShape(20.dp))
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(iconRes), contentDescription = null, tint = cs.primary, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(14.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
    }
}

@Composable
private fun SheetDeleteButton(label: String, enabled: Boolean, isDeleting: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = cs.error, contentColor = cs.onError),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 16.dp)
            .heightIn(min = 56.dp),
    ) {
        if (isDeleting) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = cs.onError,
                strokeCap = StrokeCap.Round,
            )
        } else {
            Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, maxLines = 2)
    }
}

// endregion

// region Dialogs and messages

@Composable
private fun ConfirmDeleteDialog(
    dialog: ConfirmDialogState,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val context = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val title: String
    val message: String
    val confirmLabel: String
    when (dialog) {
        is ConfirmDialogState.SingleItem -> {
            title = stringResource(R.string.manage_downloads_delete_manga_title)
            message = stringResource(
                R.string.manage_downloads_delete_item_message,
                dialog.title,
                FileSize.BYTES.format(context, dialog.bytes),
            )
            confirmLabel = stringResource(R.string.delete)
        }

        is ConfirmDialogState.Group -> {
            val count = dialog.keys.size
            title = if (dialog.isEverything) {
                stringResource(R.string.manage_downloads_delete_all_manga_title)
            } else {
                pluralStringResource(R.plurals.manage_downloads_delete_manga_count_title, count, count)
            }
            message = pluralStringResource(
                R.plurals.manage_downloads_delete_message,
                count,
                count,
                FileSize.BYTES.format(context, dialog.bytes),
            )
            confirmLabel = stringResource(
                if (dialog.isEverything) R.string.manage_downloads_delete_all else R.string.delete,
            )
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = cs.error) },
        title = { Text(title, textAlign = TextAlign.Center) },
        text = { Text(message) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = cs.error, contentColor = cs.onError),
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
        containerColor = cs.surfaceContainerHigh,
    )
}

/** The snackbar text for a result, in the app's language. */
private fun StatusMessage.format(context: Context): String {
    val res = context.resources
    fun size(bytes: Long) = FileSize.BYTES.format(context, bytes)
    return when (this) {
        is StatusMessage.ItemsDeleted -> {
            val main = res.getQuantityString(
                R.plurals.manage_downloads_deleted_manga,
                deletedCount,
                deletedCount,
                size(freedBytes),
            )
            if (failedCount > 0) {
                context.getString(
                    R.string.download_summary_pattern,
                    main,
                    res.getQuantityString(R.plurals.manage_downloads_some_failed, failedCount, failedCount),
                )
            } else {
                main
            }
        }

        StatusMessage.ItemsDeleteFailed -> context.getString(R.string.manage_downloads_delete_failed)

        is StatusMessage.ItemDeleted ->
            context.getString(R.string.manage_downloads_deleted_item, title, size(freedBytes))

        is StatusMessage.ItemDeleteFailed -> context.getString(R.string.manage_downloads_delete_item_failed, title)

        is StatusMessage.ReadChaptersCleaned -> res.getQuantityString(
            R.plurals.manage_downloads_cleaned_chapters,
            count,
            count,
        )

        StatusMessage.NothingToClean -> context.getString(R.string.manage_downloads_nothing_to_clean)

        StatusMessage.CleanFailed -> context.getString(R.string.manage_downloads_clean_failed)

        is StatusMessage.ChaptersDeleted -> res.getQuantityString(
            R.plurals.manage_downloads_deleted_chapters,
            count,
            count,
            size(freedBytes),
        )

        StatusMessage.ChaptersDeleteFailed -> context.getString(R.string.manage_downloads_delete_chapters_failed)
    }
}

// endregion
