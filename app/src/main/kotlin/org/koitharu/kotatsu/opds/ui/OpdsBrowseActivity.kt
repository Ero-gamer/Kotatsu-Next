package org.koitharu.kotatsu.opds.ui

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.text.format.Formatter
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.nav.router
import org.koitharu.kotatsu.core.ui.BaseActivityEntryPoint
import org.koitharu.kotatsu.core.ui.compose.ExpressiveCard
import org.koitharu.kotatsu.core.ui.compose.ExpressiveCenteredLoading
import org.koitharu.kotatsu.core.ui.compose.ExpressiveEmptyCard
import org.koitharu.kotatsu.core.ui.compose.ExpressiveScreenSurface
import org.koitharu.kotatsu.core.ui.compose.ExpressiveTopBar
import org.koitharu.kotatsu.core.util.ext.observeEvent
import org.koitharu.kotatsu.opds.data.OpdsAcquisition
import org.koitharu.kotatsu.opds.data.OpdsCatalogue
import org.koitharu.kotatsu.opds.data.OpdsEntry
import org.koitharu.kotatsu.opds.data.OpdsFormat
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.stats.ui.compose.StatsTheme
import javax.inject.Inject
import android.graphics.Color as AndroidColor

@AndroidEntryPoint
class OpdsBrowseActivity : AppCompatActivity() {

    @Inject
    lateinit var coil: ImageLoader

    private val viewModel: OpdsBrowseViewModel by viewModels()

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
        viewModel.openFeed.observeEvent(this) {
            start(this, viewModel.catalogue?.id.orEmpty(), it.url, it.title)
        }
        setContent {
            val snackbar = remember { SnackbarHostState() }
            val scope = rememberCoroutineScope()
            val resources = LocalContext.current.resources
            LaunchedEffect(Unit) {
                viewModel.onError.observeEvent(this@OpdsBrowseActivity) { error ->
                    scope.launch { snackbar.showSnackbar(describeOpdsError(error, resources)) }
                }
            }
            StatsTheme {
                ExpressiveScreenSurface {
                    OpdsBrowseScreen(
                        viewModel = viewModel,
                        imageLoader = coil,
                        snackbar = snackbar,
                        onBack = { finish() },
                        onOpenFolder = { entry ->
                            entry.navigationUrl?.let {
                                start(this, viewModel.catalogue?.id.orEmpty(), it, entry.title)
                            }
                        },
                        onOpenBook = { router.openDetails(it) },
                    )
                }
            }
        }
    }

    companion object {

        const val KEY_CATALOGUE = "opds_catalogue"
        const val KEY_URL = "opds_url"
        const val KEY_TITLE = "opds_title"

        fun start(context: Context, catalogueId: String, url: String? = null, title: String? = null) {
            context.startActivity(
                Intent(context, OpdsBrowseActivity::class.java)
                    .putExtra(KEY_CATALOGUE, catalogueId)
                    .putExtra(KEY_URL, url)
                    .putExtra(KEY_TITLE, title),
            )
        }
    }
}

private const val SEARCH_REPEAT_MS = 1_000L
private const val LOAD_MORE_DISTANCE = 4

@Composable
private fun OpdsBrowseScreen(
    viewModel: OpdsBrowseViewModel,
    imageLoader: ImageLoader,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
    onOpenFolder: (OpdsEntry) -> Unit,
    onOpenBook: (Manga) -> Unit,
) {
    val entries by viewModel.entries.collectAsState()
    val error by viewModel.error.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val canSearch by viewModel.canSearch.collectAsState()
    val title by viewModel.title.collectAsState()
    val selected by viewModel.selected.collectAsState()
    val download by viewModel.download.collectAsState()
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    var lastSearch by remember { mutableStateOf<String?>(null) }
    var lastSearchAt by remember { mutableStateOf(0L) }
    val catalogue = viewModel.catalogue

    fun submit() {
        val terms = query.trim()
        if (terms.isEmpty()) return
        // A hardware Enter submits twice (key down and up): one search, one screen, one request
        val now = SystemClock.elapsedRealtime()
        if (terms == lastSearch && now - lastSearchAt < SEARCH_REPEAT_MS) return
        lastSearch = terms
        lastSearchAt = now
        viewModel.search(terms)
    }

    Column(Modifier.fillMaxSize()) {
        ExpressiveTopBar(
            title = title,
            onBack = onBack,
            actions = {
                if (canSearch) {
                    IconButton(onClick = { searching = !searching }) {
                        Icon(
                            if (searching) Icons.Rounded.Close else Icons.Rounded.Search,
                            contentDescription = stringResource(R.string.opds_search_hint),
                        )
                    }
                }
            },
        )
        if (searching && canSearch) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.opds_search_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        when {
            error != null -> Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ExpressiveEmptyCard(
                    title = stringResource(R.string.error_occurred),
                    summary = describeOpdsError(error ?: return@Column, LocalContext.current.resources),
                )
                Button(onClick = viewModel::reload, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text(stringResource(R.string.try_again))
                }
            }

            entries.isEmpty() && isLoading -> ExpressiveCenteredLoading(stringResource(R.string.loading_))

            entries.isEmpty() -> Column(Modifier.padding(16.dp)) {
                ExpressiveEmptyCard(
                    title = stringResource(R.string.opds_catalogues_short),
                    summary = stringResource(R.string.opds_empty_feed),
                    iconPainterRes = R.drawable.ic_folder_file,
                )
            }

            else -> {
                val listState = rememberLazyListState()
                LaunchedEffect(listState, entries.size) {
                    snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
                        .collect { last ->
                            if (last >= entries.size - LOAD_MORE_DISTANCE) viewModel.loadMore()
                        }
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(entries) { entry ->
                        EntryRow(
                            entry = entry,
                            catalogue = catalogue,
                            imageLoader = imageLoader,
                            onClick = {
                                if (entry.isBook) {
                                    sheetOpen = viewModel.select(entry)
                                } else {
                                    onOpenFolder(entry)
                                }
                            },
                        )
                    }
                }
            }
        }
        SnackbarHost(snackbar, modifier = Modifier.navigationBarsPadding())
    }

    val entry = selected
    if (sheetOpen && entry != null) {
        BookSheet(
            entry = entry,
            catalogue = catalogue,
            imageLoader = imageLoader,
            download = download,
            onDownload = viewModel::startDownload,
            onCancel = viewModel::cancelDownload,
            onOpen = {
                sheetOpen = false
                viewModel.select(null)
                onOpenBook(it)
            },
            onDismiss = {
                sheetOpen = false
                viewModel.select(null)
            },
        )
    }
}

@Composable
private fun EntryRow(
    entry: OpdsEntry,
    catalogue: OpdsCatalogue?,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
) {
    ExpressiveCard {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (entry.isBook) {
                OpdsCover(imageLoader, catalogue, entry.thumbnailUrl ?: entry.coverUrl, R.drawable.ic_book_page)
            } else {
                OpdsCover(imageLoader, catalogue, entry.thumbnailUrl, R.drawable.ic_folder_file)
            }
            Column(
                Modifier
                    .weight(1f)
                    .padding(horizontal = 14.dp),
            ) {
                Text(
                    entry.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = if (entry.isBook) entry.authors.joinToString(", ") else entry.summary.orEmpty()
                if (subtitle.isNotEmpty()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (entry.isBook) {
                    val formats = entry.sortedAcquisitions.map { it.format }.distinct()
                        .filter { it.isSupported || it == OpdsFormat.PDF }
                        .joinToString(", ") { it.name }
                    if (formats.isNotEmpty()) {
                        Text(
                            formats,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

/** Details of one book, the formats it comes in, and the download. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BookSheet(
    entry: OpdsEntry,
    catalogue: OpdsCatalogue?,
    imageLoader: ImageLoader,
    download: OpdsDownloadState,
    onDownload: (OpdsAcquisition) -> Unit,
    onCancel: () -> Unit,
    onOpen: (Manga) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                OpdsCover(
                    imageLoader,
                    catalogue,
                    entry.coverUrl ?: entry.thumbnailUrl,
                    R.drawable.ic_book_page,
                    width = 96.dp,
                    height = 138.dp,
                )
                Column(Modifier.padding(start = 16.dp)) {
                    Text(entry.title, style = MaterialTheme.typography.titleLarge)
                    if (entry.authors.isNotEmpty()) {
                        Text(
                            entry.authors.joinToString(", "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (!entry.summary.isNullOrEmpty()) {
                Text(entry.summary, style = MaterialTheme.typography.bodyMedium)
            }
            when (download) {
                is OpdsDownloadState.Running -> {
                    if (download.total > 0) {
                        val percent = (download.done * 100 / download.total).toInt().coerceIn(0, 100)
                        LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
                        Text(stringResource(R.string.opds_downloading_percent, percent))
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(stringResource(R.string.opds_downloading))
                    }
                    TextButton(onClick = onCancel) { Text(stringResource(android.R.string.cancel)) }
                }

                is OpdsDownloadState.Done -> {
                    Text(stringResource(R.string.opds_downloaded), style = MaterialTheme.typography.titleSmall)
                    Button(onClick = { onOpen(download.manga.manga) }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.opds_open))
                    }
                }

                else -> {
                    if (download is OpdsDownloadState.Failed) {
                        Text(
                            describeOpdsError(download.error, context.resources),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    for (acquisition in entry.sortedAcquisitions) {
                        val format = acquisition.format
                        val size = acquisition.length?.let { Formatter.formatShortFileSize(context, it) }
                        val label = format.name.takeUnless { format == OpdsFormat.OTHER }
                            ?: acquisition.mimeType.ifEmpty { stringResource(R.string.unknown) }
                        FilledTonalButton(
                            onClick = { onDownload(acquisition) },
                            enabled = format.isSupported,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                when {
                                    !format.isSupported -> stringResource(R.string.opds_format_unsupported, label)
                                    size != null -> stringResource(R.string.opds_download_format_size, label, size)
                                    else -> stringResource(R.string.opds_download_format, label)
                                },
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
