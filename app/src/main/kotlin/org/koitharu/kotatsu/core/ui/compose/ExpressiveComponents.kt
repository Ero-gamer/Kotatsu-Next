package org.koitharu.kotatsu.core.ui.compose

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.parsers.model.MangaSource
import org.koitharu.kotatsu.stats.ui.compose.StatsHue
import org.koitharu.kotatsu.stats.ui.compose.rememberCover

/** By the real surface rather than the system flag, so AMOLED and forced themes are judged right. */
@Composable
internal fun isExpressiveDark(): Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f

/** The card every row sits on; on dark and AMOLED surfaces a hairline keeps its edge visible. */
@Composable
internal fun ExpressiveCard(
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    content: @Composable () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val dark = isExpressiveDark()
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = if (highlighted) cs.secondaryContainer else cs.surfaceContainer,
        contentColor = if (highlighted) cs.onSecondaryContainer else cs.onSurface,
        border = when {
            highlighted -> BorderStroke(2.dp, cs.primary)
            dark -> BorderStroke(1.dp, cs.outlineVariant)
            else -> null
        },
    ) {
        content()
    }
}

/** The screen's root: the background colour, and the content colour that icons and plain text fall back to. */
@Composable
internal fun ExpressiveScreenSurface(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        content()
    }
}

/** Back arrow, title (up to two lines, so long translations wrap instead of clipping) and actions. */
@Composable
internal fun ExpressiveTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .heightIn(min = 64.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back))
        }
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 4.dp),
        )
        actions()
    }
}

/** A series cover, with the title's initial until (or unless) it loads. */
@Composable
internal fun ExpressiveCover(
    url: String?,
    source: MangaSource?,
    title: String,
    modifier: Modifier = Modifier,
    width: Dp = 52.dp,
    height: Dp = 74.dp,
) {
    val cover by rememberCover(url?.takeIf { it.isNotBlank() }, source)
    val cs = MaterialTheme.colorScheme
    Box(
        modifier
            .size(width, height)
            .clip(RoundedCornerShape(12.dp))
            .background(cs.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        val bitmap = cover
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                title.trim().firstOrNull()?.uppercase() ?: "?",
                style = MaterialTheme.typography.titleLarge,
                color = cs.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

/** A pill in one of the hue families' pastel tones, whose ink passes 4.5:1 in light and dark alike. */
@Composable
internal fun ExpressiveHuePill(text: String, hue: StatsHue, icon: ImageVector? = null) {
    Surface(shape = CircleShape, color = Color(hue.pastel), contentColor = Color(hue.onPastel)) {
        Row(
            Modifier.padding(start = if (icon != null) 6.dp else 10.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
            }
            Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun ExpressiveEmptyCard(
    title: String,
    summary: String,
    icon: ImageVector? = null,
    iconPainterRes: Int = 0,
) {
    val cs = MaterialTheme.colorScheme
    ExpressiveCard {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(shape = CircleShape, color = cs.primaryContainer, contentColor = cs.onPrimaryContainer) {
                Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                    if (icon != null) {
                        Icon(icon, contentDescription = null, modifier = Modifier.size(30.dp))
                    } else if (iconPainterRes != 0) {
                        Icon(
                            painterResource(iconPainterRes),
                            contentDescription = null,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(
                summary,
                style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
internal fun ColumnScope.ExpressiveCenteredLoading(label: String) {
    Column(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(56.dp),
            strokeWidth = 5.dp,
            strokeCap = StrokeCap.Round,
            trackColor = MaterialTheme.colorScheme.primaryContainer,
        )
        Spacer(Modifier.height(20.dp))
        Text(label, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
    }
}
