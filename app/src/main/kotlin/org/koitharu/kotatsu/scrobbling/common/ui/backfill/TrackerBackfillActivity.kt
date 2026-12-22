package org.koitharu.kotatsu.scrobbling.common.ui.backfill

import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.nav.AppRouter
import org.koitharu.kotatsu.core.ui.BaseActivityEntryPoint
import org.koitharu.kotatsu.core.ui.compose.ExpressiveCard
import org.koitharu.kotatsu.core.ui.compose.ExpressiveCover
import org.koitharu.kotatsu.core.ui.compose.ExpressiveEmptyCard
import org.koitharu.kotatsu.core.ui.compose.ExpressiveHuePill
import org.koitharu.kotatsu.core.ui.compose.ExpressiveScreenSurface
import org.koitharu.kotatsu.core.ui.compose.ExpressiveTopBar
import org.koitharu.kotatsu.parsers.model.Manga
import org.koitharu.kotatsu.scrobbling.common.domain.TrackerTitleMatcher
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblerManga
import org.koitharu.kotatsu.scrobbling.common.domain.model.ScrobblerService
import org.koitharu.kotatsu.scrobbling.common.ui.backfill.TrackerBackfillViewModel.AutoMatchRowUi
import org.koitharu.kotatsu.scrobbling.common.ui.backfill.TrackerBackfillViewModel.ManualItemStatus
import org.koitharu.kotatsu.scrobbling.common.ui.backfill.TrackerBackfillViewModel.ManualItemUi
import org.koitharu.kotatsu.scrobbling.common.ui.backfill.TrackerBackfillViewModel.Phase
import org.koitharu.kotatsu.scrobbling.common.ui.backfill.TrackerBackfillViewModel.RowStatus
import org.koitharu.kotatsu.scrobbling.common.ui.backfill.TrackerBackfillViewModel.UiState
import org.koitharu.kotatsu.stats.ui.compose.LocalStatsCovers
import org.koitharu.kotatsu.stats.ui.compose.StatsCovers
import org.koitharu.kotatsu.stats.ui.compose.StatsHue
import org.koitharu.kotatsu.stats.ui.compose.StatsTheme
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt

/**
 * Two-step library backfill:
 * Step 1 — Review & link confident auto-matched titles in bulk.
 * Step 2 — Step through remaining titles one by one with ranked most-probable tracker candidates + live search.
 */
@AndroidEntryPoint
class TrackerBackfillActivity : AppCompatActivity() {

    private val viewModel: TrackerBackfillViewModel by viewModels()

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
                        TrackerBackfillScreen(
                            state = state,
                            onBack = { finish() },
                            onRescan = viewModel::rescan,
                            onStopScanAndProceed = viewModel::stopScanAndProceed,
                            onToggleAutoRow = viewModel::toggleAutoRowSelected,
                            onToggleAllAuto = viewModel::toggleAllAutoSelected,
                            onLinkSelectedAuto = viewModel::linkSelectedAuto,
                            onProceedToManual = viewModel::proceedToManualStep,
                            onLinkCurrentManual = viewModel::linkCurrentManual,
                            onSkipCurrentManual = viewModel::skipCurrentManual,
                            onPreviousManual = viewModel::previousManual,
                            onFinishManual = viewModel::finishManual,
                            searchTrackerRanked = viewModel::searchTrackerRanked,
                            onDone = { finish() },
                        )
                    }
                }
            }
        }
    }

    companion object {

        fun newIntent(context: Context, service: ScrobblerService? = null): Intent =
            Intent(context, TrackerBackfillActivity::class.java).apply {
                if (service != null) {
                    putExtra(AppRouter.KEY_ID, service.id)
                }
            }
    }
}

// region Screen

@Composable
private fun TrackerBackfillScreen(
    state: UiState,
    onBack: () -> Unit,
    onRescan: () -> Unit,
    onStopScanAndProceed: () -> Unit,
    onToggleAutoRow: (ScrobblerService, Long) -> Unit,
    onToggleAllAuto: () -> Unit,
    onLinkSelectedAuto: () -> Unit,
    onProceedToManual: () -> Unit,
    onLinkCurrentManual: (ScrobblerManga) -> Unit,
    onSkipCurrentManual: (Boolean) -> Unit,
    onPreviousManual: () -> Unit,
    onFinishManual: () -> Unit,
    searchTrackerRanked: suspend (ScrobblerService, String, Manga) -> List<TrackerTitleMatcher.ScoredCandidate>,
    onDone: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val phase = state.phase
    val isBusy = phase == Phase.APPLYING_AUTO || state.isLinkingManual

    Column(
        Modifier
            .fillMaxSize()
            .background(cs.background)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
    ) {
        ExpressiveTopBar(title = stringResource(R.string.tracker_backfill), onBack = onBack) {
            if (phase != Phase.NO_TRACKER) {
                IconButton(onClick = onRescan, enabled = !isBusy) {
                    Icon(Icons.Rounded.Refresh, contentDescription = TrackerUiText.RESCAN)
                }
            }
        }
        if (state.connectedServices.isNotEmpty()) {
            UnifiedConnectedTrackersStrip(
                services = state.connectedServices,
                progress = state.serviceProgress,
                isScanning = phase == Phase.SCANNING,
            )
        }
        if (phase != Phase.NO_TRACKER && phase != Phase.DONE) {
            BackfillStepBar(
                phase = phase,
                autoCount = state.autoRows.size,
                manualCount = state.manualQueue.size,
            )
        }

        when (phase) {
            Phase.NO_TRACKER -> {
                TrackerEmptyState(
                    title = stringResource(R.string.tracker_no_connected_title),
                    summary = stringResource(R.string.tracker_no_connected_summary),
                    modifier = Modifier.weight(1f),
                )
            }

            Phase.SCANNING -> {
                ScanningStepContent(
                    state = state,
                    onStopAndProceed = onStopScanAndProceed,
                    modifier = Modifier.weight(1f),
                )
            }

            Phase.APPLYING_AUTO -> {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(top = 16.dp),
                ) {
                    TrackerProgressCard(
                        label = TrackerUiText.linking(state.applyCompleted, state.applyTotal),
                        completed = state.applyCompleted,
                        total = state.applyTotal,
                    )
                }
            }

            Phase.STEP_AUTO -> {
                AutoMatchStepContent(
                    state = state,
                    onToggleRow = onToggleAutoRow,
                    onToggleAll = onToggleAllAuto,
                    onLinkSelected = onLinkSelectedAuto,
                    onProceedToManual = onProceedToManual,
                    onDone = onDone,
                    modifier = Modifier.weight(1f),
                )
            }

            Phase.STEP_MANUAL -> {
                ManualReviewStepContent(
                    state = state,
                    onLinkCandidate = onLinkCurrentManual,
                    onSkip = onSkipCurrentManual,
                    onPrevious = onPreviousManual,
                    onFinish = onFinishManual,
                    searchTrackerRanked = searchTrackerRanked,
                    modifier = Modifier.weight(1f),
                )
            }

            Phase.DONE -> {
                DoneStepContent(
                    state = state,
                    onDone = onDone,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun UnifiedConnectedTrackersStrip(
    services: List<ScrobblerService>,
    progress: Map<ScrobblerService, TrackerBackfillViewModel.ServiceScanProgress>,
    isScanning: Boolean,
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        services.forEach { svc ->
            val p = progress[svc]
            val isDone = isScanning && p != null && p.isDone
            Surface(
                color = if (isDone) trackerAccent(StatsHue.EMERALD).copy(alpha = 0.14f) else cs.surfaceContainerHigh,
                contentColor = if (isDone) trackerAccent(StatsHue.EMERALD) else cs.onSurfaceVariant,
                shape = CircleShape,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        painter = painterResource(svc.iconResId),
                        contentDescription = null,
                        tint = Color.Unspecified,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = stringResource(svc.titleResId),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                    )
                    if (isScanning && p != null && p.total > 0) {
                        if (p.isDone) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                            )
                        } else {
                            Text(
                                text = "${p.completed}/${p.total}",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BackfillStepBar(
    phase: Phase,
    autoCount: Int,
    manualCount: Int,
) {
    val step1Active = phase == Phase.SCANNING || phase == Phase.STEP_AUTO || phase == Phase.APPLYING_AUTO
    val step1Done = phase == Phase.STEP_MANUAL
    val step2Active = phase == Phase.STEP_MANUAL
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StepPill(
            number = "1",
            label = if (autoCount > 0) "Auto-match ($autoCount)" else "Auto-match",
            active = step1Active,
            done = step1Done,
            modifier = Modifier.weight(1f),
        )
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(18.dp),
        )
        StepPill(
            number = "2",
            label = if (manualCount > 0) "Pick one by one ($manualCount)" else "Pick one by one",
            active = step2Active,
            done = false,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun StepPill(
    number: String,
    label: String,
    active: Boolean,
    done: Boolean,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val container = when {
        done -> trackerAccent(StatsHue.EMERALD).copy(alpha = 0.14f)
        active -> cs.primaryContainer
        else -> cs.surfaceContainerHigh
    }
    val content = when {
        done -> trackerAccent(StatsHue.EMERALD)
        active -> cs.onPrimaryContainer
        else -> cs.onSurfaceVariant
    }
    Surface(
        color = container,
        contentColor = content,
        shape = CircleShape,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (done) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(15.dp))
            } else {
                Text(number, style = MaterialTheme.typography.labelMedium)
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ScanningStepContent(
    state: UiState,
    onStopAndProceed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TrackerProgressCard(
            label = TrackerUiText.scanning(state.scanCompleted, state.scanTotal),
            completed = state.scanCompleted,
            total = state.scanTotal,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ExpressiveHuePill(
                text = "Auto-matched · ${state.autoRows.size}",
                hue = StatsHue.EMERALD,
                icon = Icons.Rounded.CheckCircle,
            )
            ExpressiveHuePill(
                text = "Manual · ${state.manualQueue.size}",
                hue = StatsHue.MARIGOLD,
                icon = Icons.Rounded.Info,
            )
        }
        if (state.scanCompleted >= 1) {
            FilledTonalButton(
                onClick = onStopAndProceed,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .heightIn(min = 48.dp),
            ) {
                Text(
                    text = "Stop & review ${state.scanCompleted} scanned now",
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun AutoMatchStepContent(
    state: UiState,
    onToggleRow: (ScrobblerService, Long) -> Unit,
    onToggleAll: () -> Unit,
    onLinkSelected: () -> Unit,
    onProceedToManual: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val autoRows = state.autoRows
    val manualCount = state.manualQueue.size
    val nothingLeft = autoRows.isEmpty() && manualCount == 0

    Column(modifier = modifier.fillMaxWidth()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (nothingLeft) {
                item(key = "empty") {
                    ExpressiveEmptyCard(
                        title = TrackerUiText.ALL_LINKED_TITLE,
                        summary = TrackerUiText.ALL_LINKED_SUMMARY,
                        icon = Icons.Rounded.CheckCircle,
                    )
                }
            } else {
                item(key = "header-auto") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f)) {
                            TrackerSectionHeader(
                                title = TrackerUiText.AUTO_MATCHED,
                                count = autoRows.size,
                                icon = Icons.Rounded.CheckCircle,
                                hue = StatsHue.EMERALD,
                            )
                        }
                        if (autoRows.isNotEmpty()) {
                            TextButton(onClick = onToggleAll) {
                                Text(if (state.allAutoSelected) "Clear" else "Select all")
                            }
                        }
                    }
                }
                if (manualCount > 0) {
                    item(key = "next-step-hint") {
                        Text(
                            text = "$manualCount remaining titles will be picked one by one in Step 2.",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
                items(autoRows, key = { "auto-${it.service.id}-${it.manga.id}" }) { row ->
                    AutoMatchStepCard(
                        row = row,
                        service = row.service,
                        onToggle = { onToggleRow(row.service, row.manga.id) },
                    )
                }
            }
        }

        Surface(
            color = cs.surfaceContainer,
            shadowElevation = 0.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (nothingLeft) {
                    Button(
                        onClick = onDone,
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp),
                    ) {
                        Text(stringResource(R.string.done), style = MaterialTheme.typography.labelLarge)
                    }
                } else {
                    val selected = state.selectedAutoCount
                    Button(
                        onClick = onLinkSelected,
                        enabled = selected > 0,
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp),
                    ) {
                        Text(
                            text = if (manualCount > 0) {
                                "Link $selected & continue to Step 2"
                            } else {
                                stringResource(R.string.tracker_link_and_sync, selected)
                            },
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                    if (manualCount > 0) {
                        OutlinedButton(
                            onClick = onProceedToManual,
                            shape = CircleShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp),
                        ) {
                            Text(
                                text = "Skip to manual review ($manualCount)",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoMatchStepCard(
    row: AutoMatchRowUi,
    service: ScrobblerService?,
    onToggle: () -> Unit,
) {
    val linked = row.status == RowStatus.LINKED
    val match = row.matched
    ExpressiveCard {
        Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 14.dp, bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ExpressiveCover(row.manga.coverUrl, row.manga.source, row.manga.title)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        row.manga.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (row.localChapter > 0) {
                        Spacer(Modifier.height(6.dp))
                        TrackerChapterBadge(row.localChapter)
                    }
                }
                if (linked) {
                    Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = TrackerUiText.LINKED,
                        tint = trackerAccent(StatsHue.EMERALD),
                        modifier = Modifier
                            .padding(12.dp)
                            .size(24.dp),
                    )
                } else {
                    Checkbox(checked = row.isSelected, onCheckedChange = { onToggle() })
                }
            }
            TrackerMatchConnector()
            Row(verticalAlignment = Alignment.CenterVertically) {
                ExpressiveCover(match.cover, null, match.name)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    if (service != null) {
                        TrackerServiceLabel(service)
                        Spacer(Modifier.height(4.dp))
                    }
                    Text(
                        match.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!match.altName.isNullOrBlank() && !match.altName.equals(match.name, ignoreCase = true)) {
                        Text(
                            match.altName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ManualReviewStepContent(
    state: UiState,
    onLinkCandidate: (ScrobblerManga) -> Unit,
    onSkip: (Boolean) -> Unit,
    onPrevious: () -> Unit,
    onFinish: () -> Unit,
    searchTrackerRanked: suspend (ScrobblerService, String, Manga) -> List<TrackerTitleMatcher.ScoredCandidate>,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val item = state.currentManualItem ?: return
    val total = state.manualQueue.size.coerceAtLeast(1)
    val currentNum = (state.manualIndex + 1).coerceIn(1, total)
    val targetProgress = currentNum.toFloat() / total.toFloat()
    val animatedProgress by animateFloatAsState(targetValue = targetProgress, label = "manualProgress")

    Column(modifier = modifier.fillMaxWidth()) {
        // Progress header for Step 2
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Title $currentNum of $total",
                    style = MaterialTheme.typography.titleSmall,
                    color = cs.onSurface,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onFinish, enabled = !state.isLinkingManual) {
                    Text("Finish")
                }
            }
            LinearProgressIndicator(
                progress = { animatedProgress },
                strokeCap = StrokeCap.Round,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
            )
        }

        // Guided one-by-one card + live search + most probable candidates
        AnimatedContent(
            targetState = item,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            contentKey = { "${it.service.id}-${it.manga.id}" },
            label = "manualItemTransition",
            modifier = Modifier.weight(1f),
        ) { activeItem ->
            ManualSingleMangaPage(
                item = activeItem,
                service = activeItem.service,
                isLinking = state.isLinkingManual,
                linkingCandidateId = state.linkingCandidateId,
                errorMessage = state.manualError,
                onLinkCandidate = onLinkCandidate,
                searchTrackerRanked = searchTrackerRanked,
            )
        }

        // Bottom navigation bar for Step 2
        Surface(
            color = cs.surfaceContainer,
            shadowElevation = 0.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onPrevious,
                    enabled = state.manualIndex > 0 && !state.isLinkingManual,
                    shape = CircleShape,
                    modifier = Modifier.heightIn(min = 46.dp),
                ) {
                    Text("Back")
                }
                FilledTonalButton(
                    onClick = { onSkip(false) },
                    enabled = !state.isLinkingManual,
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 46.dp),
                ) {
                    Text(stringResource(R.string.skip))
                }
                TextButton(
                    onClick = { onSkip(true) },
                    enabled = !state.isLinkingManual,
                ) {
                    Text("Don't ask")
                }
            }
        }
    }
}

@Composable
private fun ManualSingleMangaPage(
    item: ManualItemUi,
    service: ScrobblerService,
    isLinking: Boolean,
    linkingCandidateId: Long?,
    errorMessage: String?,
    onLinkCandidate: (ScrobblerManga) -> Unit,
    searchTrackerRanked: suspend (ScrobblerService, String, Manga) -> List<TrackerTitleMatcher.ScoredCandidate>,
) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val itemKey = "${item.service.id}-${item.manga.id}"
    var query by remember(itemKey) { mutableStateOf("") }
    var searching by remember(itemKey) { mutableStateOf(false) }
    var searchResults by remember(itemKey) { mutableStateOf<List<TrackerTitleMatcher.ScoredCandidate>?>(null) }

    LaunchedEffect(itemKey, query) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            searchResults = null
            searching = false
            return@LaunchedEffect
        }
        delay(350L)
        searching = true
        searchResults = try {
            searchTrackerRanked(service, trimmed, item.manga)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        } finally {
            searching = false
        }
    }

    val displayedCandidates = searchResults ?: item.candidates

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Current Manga Hero Card
        item(key = "hero-$itemKey") {
            ExpressiveCard {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ExpressiveCover(
                        url = item.manga.coverUrl,
                        source = item.manga.source,
                        title = item.manga.title,
                        width = 58.dp,
                        height = 82.dp,
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        TrackerServiceLabel(service)
                        Text(
                            text = item.manga.title,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val alt = item.manga.altTitles.firstOrNull {
                            it.isNotBlank() && !it.equals(item.manga.title, ignoreCase = true)
                        }
                        if (alt != null) {
                            Text(
                                text = alt,
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (item.localChapter > 0) {
                                TrackerChapterBadge(item.localChapter)
                            }
                            if (item.status == ManualItemStatus.LINKED && item.linkedMatch != null) {
                                ExpressiveHuePill(
                                    text = "Linked · ${item.linkedMatch.name}",
                                    hue = StatsHue.EMERALD,
                                    icon = Icons.Rounded.CheckCircle,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Inline Search Bar
        item(key = "search-$itemKey") {
            TrackerSearchField(
                query = query,
                onQueryChange = { query = it },
                onSearch = {
                    val trimmed = query.trim()
                    if (trimmed.isNotEmpty()) {
                        scope.launch {
                            searching = true
                            searchResults = runCatching {
                                searchTrackerRanked(service, trimmed, item.manga)
                            }.getOrDefault(emptyList())
                            searching = false
                        }
                    }
                },
                isSearching = searching,
            )
        }

        if (errorMessage != null) {
            item(key = "error") {
                Surface(
                    color = cs.errorContainer,
                    contentColor = cs.onErrorContainer,
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                    )
                }
            }
        }

        // Section heading for ranked candidates
        item(key = "candidates-header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (searchResults != null) "Search results" else "Most probable matches",
                    style = MaterialTheme.typography.titleSmall,
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (searching) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                }
            }
        }

        if (!searching && displayedCandidates.isEmpty()) {
            item(key = "no-candidates") {
                ExpressiveEmptyCard(
                    title = "No close matches found",
                    summary = "Try typing a shorter title or alternative name in the search bar above, or tap Skip.",
                    icon = Icons.Rounded.Search,
                )
            }
        } else {
            items(
                items = displayedCandidates,
                key = { "cand-${it.manga.id}" },
            ) { scored ->
                val isTop = displayedCandidates.firstOrNull()?.manga?.id == scored.manga.id
                ScoredCandidateCard(
                    scored = scored,
                    isTopCandidate = isTop,
                    service = service,
                    isLinkingThis = isLinking && linkingCandidateId == scored.manga.id,
                    enabled = !isLinking,
                    onClick = { onLinkCandidate(scored.manga) },
                )
            }
        }
    }
}

@Composable
private fun ScoredCandidateCard(
    scored: TrackerTitleMatcher.ScoredCandidate,
    isTopCandidate: Boolean,
    service: ScrobblerService?,
    isLinkingThis: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val candidate = scored.manga
    val pct = (scored.score * 100f).roundToInt().coerceIn(0, 100)
    val highlightBest = isTopCandidate && scored.score >= 0.70f

    Surface(
        color = cs.surfaceContainerLow,
        shape = RoundedCornerShape(20.dp),
        border = if (highlightBest) {
            BorderStroke(1.5.dp, trackerAccent(StatsHue.EMERALD).copy(alpha = 0.55f))
        } else {
            BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.45f))
        },
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ExpressiveCover(candidate.cover, null, candidate.name)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (highlightBest) {
                    ExpressiveHuePill(
                        text = "Best match · $pct%",
                        hue = StatsHue.EMERALD,
                        icon = Icons.Rounded.CheckCircle,
                    )
                } else if (pct >= 45) {
                    ExpressiveHuePill(
                        text = "$pct% match",
                        hue = StatsHue.MARIGOLD,
                    )
                } else if (service != null) {
                    TrackerServiceLabel(service)
                }
                Text(
                    text = candidate.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!candidate.altName.isNullOrBlank() &&
                    !candidate.altName.equals(candidate.name, ignoreCase = true)
                ) {
                    Text(
                        text = candidate.altName,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            if (isLinkingThis) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
            } else {
                Icon(
                    Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = "Link",
                    tint = cs.primary,
                )
            }
        }
    }
}

@Composable
private fun DoneStepContent(
    state: UiState,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Column(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TrackerSuccessBanner(
                text = if (state.linkedCount > 0) {
                    "Linked ${state.linkedCount} series (${state.autoLinkedCount} auto · " +
                        "${state.manualLinkedCount} picked manually)"
                } else {
                    "Review finished — no new series were linked."
                },
            )
            if (state.manualSkippedCount > 0) {
                Text(
                    text = "${state.manualSkippedCount} titles were skipped.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
        TrackerBottomBar(
            text = stringResource(R.string.done),
            enabled = true,
            onClick = onDone,
        )
    }
}

/** One tracker search result in the picker: cover, names and a best-match mark. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ScrobblerCandidateRow(candidate: ScrobblerManga, service: ScrobblerService?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        ExpressiveCover(candidate.cover, null, candidate.name)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                candidate.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!candidate.altName.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    candidate.altName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (candidate.isBestMatch || service != null) {
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (candidate.isBestMatch) {
                        ExpressiveHuePill(TrackerUiText.BEST_MATCH, StatsHue.EMERALD, Icons.Rounded.CheckCircle)
                    }
                    if (service != null) {
                        TrackerServiceLabel(service)
                    }
                }
            }
        }
    }
}

// endregion
