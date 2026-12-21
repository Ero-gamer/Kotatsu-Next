package org.koitharu.kotatsu.settings.appicon

import android.content.Context
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.Toast
import androidx.appcompat.content.res.AppCompatResources
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import dagger.hilt.android.AndroidEntryPoint
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.ui.BaseActivity
import org.koitharu.kotatsu.core.util.ext.consumeAllSystemBarsInsets
import org.koitharu.kotatsu.core.util.ext.systemBarsInsets
import org.koitharu.kotatsu.databinding.ActivityAppIconBinding
import org.koitharu.kotatsu.main.ui.nav.FloatingNavTheme

/** Picks the launcher icon: a style (variant) chip row above a grid of every icon design drawn in that style. */
@AndroidEntryPoint
class AppIconActivity : BaseActivity<ActivityAppIconBinding>() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(ActivityAppIconBinding.inflate(layoutInflater))
        setDisplayHomeAsUp(isEnabled = true, showUpAsClose = false)
        val initial = AppIcons.current(this)
        viewBinding.composeView.setContent {
            FloatingNavTheme {
                AppIconScreen(
                    initial = initial,
                    onPick = { icon ->
                        val ok = AppIcons.apply(this, icon)
                        Toast.makeText(
                            this,
                            if (ok) R.string.app_icon_changed else R.string.app_icon_failed,
                            Toast.LENGTH_SHORT,
                        ).show()
                        ok
                    },
                )
            }
        }
    }

    override fun onApplyWindowInsets(v: View, insets: WindowInsetsCompat): WindowInsetsCompat {
        val barsInsets = insets.systemBarsInsets
        viewBinding.composeView.updatePadding(
            left = barsInsets.left,
            right = barsInsets.right,
            bottom = barsInsets.bottom,
        )
        viewBinding.appbar.updatePadding(
            left = barsInsets.left,
            right = barsInsets.right,
            top = barsInsets.top,
        )
        return insets.consumeAllSystemBarsInsets()
    }
}

@Composable
private fun AppIconScreen(initial: AppIcon, onPick: (AppIcon) -> Boolean) {
    var applied by remember { mutableStateOf(initial) }
    var variant by remember { mutableStateOf(initial.variant) }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(104.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                text = stringResource(R.string.app_icon_style),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(AppIconVariant.entries) { v ->
                    FilterChip(
                        selected = v == variant,
                        onClick = { variant = v },
                        label = { Text(stringResource(v.label)) },
                    )
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                text = stringResource(R.string.app_icon_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items((1..AppIcons.DESIGN_COUNT).toList()) { design ->
            val icon = AppIcon(design, variant)
            IconCell(
                icon = icon,
                selected = icon == applied,
                onClick = { if (onPick(icon)) applied = icon },
            )
        }
    }
}

@Composable
private fun IconCell(icon: AppIcon, selected: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(28.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onClick)
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AndroidView(
            modifier = Modifier
                .size(88.dp)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .then(
                    if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape) else Modifier,
                ),
            factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.FIT_CENTER } },
            update = { view -> view.setImageDrawable(loadIcon(context, icon)) },
        )
        Text(
            text = stringResource(AppIcons.designNames[icon.design - 1]),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
        )
    }
}

private fun loadIcon(context: Context, icon: AppIcon) = AppIcons.resourceId(context, icon)
    .takeIf { it != 0 }
    ?.let { AppCompatResources.getDrawable(context, it) }
