package org.koitharu.kotatsu.opds.ui

import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.lifecycle.HiltViewModel
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.ui.BaseActivityEntryPoint
import org.koitharu.kotatsu.core.ui.compose.ExpressiveCard
import org.koitharu.kotatsu.core.ui.compose.ExpressiveEmptyCard
import org.koitharu.kotatsu.core.ui.compose.ExpressiveScreenSurface
import org.koitharu.kotatsu.core.ui.compose.ExpressiveTopBar
import org.koitharu.kotatsu.opds.data.OpdsCatalogue
import org.koitharu.kotatsu.opds.data.OpdsCatalogueStore
import org.koitharu.kotatsu.opds.data.isInsecureWithPassword
import org.koitharu.kotatsu.stats.ui.compose.StatsTheme
import javax.inject.Inject
import android.graphics.Color as AndroidColor

@HiltViewModel
class OpdsCataloguesViewModel @Inject constructor(
    val store: OpdsCatalogueStore,
) : ViewModel()

/** The saved catalogues: tap one to browse it, or add, edit and delete them. */
@AndroidEntryPoint
class OpdsCataloguesActivity : AppCompatActivity() {

    private val viewModel: OpdsCataloguesViewModel by viewModels()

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
            val catalogues by viewModel.store.catalogues.collectAsState()
            StatsTheme {
                ExpressiveScreenSurface {
                    OpdsCataloguesScreen(
                        catalogues = catalogues,
                        onBack = { finish() },
                        onOpen = { OpdsBrowseActivity.start(this, it.id) },
                        onSave = viewModel.store::save,
                        onDelete = { viewModel.store.delete(it.id) },
                        newId = viewModel.store::newId,
                    )
                }
            }
        }
    }
}

@Composable
private fun OpdsCataloguesScreen(
    catalogues: List<OpdsCatalogue>,
    onBack: () -> Unit,
    onOpen: (OpdsCatalogue) -> Unit,
    onSave: (OpdsCatalogue) -> Unit,
    onDelete: (OpdsCatalogue) -> Unit,
    newId: () -> String,
) {
    // The id of the catalogue being edited, "" for a new one, null when no dialog is open
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<OpdsCatalogue?>(null) }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ExpressiveTopBar(title = stringResource(R.string.opds_catalogues), onBack = onBack)
            if (catalogues.isEmpty()) {
                Box(Modifier.padding(16.dp)) {
                    ExpressiveEmptyCard(
                        title = stringResource(R.string.opds_catalogues_short),
                        summary = stringResource(R.string.opds_no_catalogues),
                        iconPainterRes = R.drawable.ic_book_page,
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(catalogues, key = { it.id }) { item ->
                        CatalogueRow(
                            item = item,
                            onOpen = { onOpen(item) },
                            onEdit = { editingId = item.id },
                            onRemove = { deleting = item },
                        )
                    }
                }
            }
        }
        FloatingActionButton(
            onClick = { editingId = "" },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(16.dp),
        ) {
            Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.opds_add_catalogue))
        }
    }

    editingId?.let { id ->
        val existing = catalogues.firstOrNull { it.id == id }
        CatalogueDialog(
            existing = existing,
            onDismiss = { editingId = null },
            onConfirm = { name, url, username, password ->
                onSave(
                    OpdsCatalogue(
                        id = existing?.id ?: newId(),
                        name = name.ifEmpty { url.toHttpUrlOrNull()?.host ?: url },
                        url = url,
                        username = username,
                        password = password,
                    ),
                )
                editingId = null
            },
        )
    }
    deleting?.let { item ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(item.name.ifEmpty { item.url }) },
            text = { Text(stringResource(R.string.opds_delete_confirm)) },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text(stringResource(android.R.string.cancel)) }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(item)
                        deleting = null
                    },
                ) { Text(stringResource(R.string.delete)) }
            },
        )
    }
}

@Composable
private fun CatalogueRow(
    item: OpdsCatalogue,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    ExpressiveCard {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpen)
                .padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painterResource(R.drawable.ic_book_page),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Column(
                Modifier
                    .weight(1f)
                    .padding(horizontal = 16.dp),
            ) {
                Text(
                    item.name.ifEmpty { item.url },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    item.url,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = onEdit) {
                Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.opds_edit_catalogue))
            }
            IconButton(onClick = onRemove) {
                Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.delete))
            }
        }
    }
}

@Composable
private fun CatalogueDialog(
    existing: OpdsCatalogue?,
    onDismiss: () -> Unit,
    onConfirm: (name: String, url: String, username: String, password: String) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(existing?.name.orEmpty()) }
    var url by rememberSaveable { mutableStateOf(existing?.url.orEmpty()) }
    var username by rememberSaveable { mutableStateOf(existing?.username.orEmpty()) }
    var password by rememberSaveable { mutableStateOf(existing?.password.orEmpty()) }
    var urlError by rememberSaveable { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (existing == null) R.string.opds_add_catalogue else R.string.opds_edit_catalogue))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = {
                        url = it
                        urlError = false
                    },
                    label = { Text(stringResource(R.string.opds_url)) },
                    singleLine = true,
                    isError = urlError,
                    supportingText = if (urlError) {
                        { Text(stringResource(R.string.opds_invalid_url)) }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(R.string.opds_username_optional)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.opds_password_optional)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                // A password over plain http is the only case warned about
                if (isInsecureWithPassword(url, password)) {
                    Text(
                        stringResource(R.string.opds_http_password_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val normalized = normalizeUrl(url)
                    if (normalized == null) {
                        urlError = true
                    } else {
                        onConfirm(name.trim(), normalized, username, password)
                    }
                },
            ) { Text(stringResource(R.string.save)) }
        },
    )
}

private fun normalizeUrl(input: String): String? {
    val text = input.trim()
    val withScheme = if (text.contains("://")) text else "https://$text"
    return withScheme.toHttpUrlOrNull()?.toString()
}
