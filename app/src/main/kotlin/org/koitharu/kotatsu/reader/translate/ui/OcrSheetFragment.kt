package org.koitharu.kotatsu.reader.translate.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.activityViewModels
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import dagger.hilt.android.AndroidEntryPoint
import org.koitharu.kotatsu.R
import org.koitharu.kotatsu.core.util.ext.getCopyableErrorDetails
import org.koitharu.kotatsu.core.util.ext.getDisplayMessage
import org.koitharu.kotatsu.reader.translate.OcrSheetState
import org.koitharu.kotatsu.reader.ui.ReaderViewModel
import org.koitharu.kotatsu.stats.ui.compose.StatsTheme

/** Shows the recognised text of the current page, or its translated blocks, with copy and share actions. */
@AndroidEntryPoint
class OcrSheetFragment : BottomSheetDialogFragment() {

    private val viewModel by activityViewModels<ReaderViewModel>()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = ComposeView(requireContext()).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        setContent {
            StatsTheme {
                val state by viewModel.ocrSheetState.collectAsState()
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    OcrSheetContent(
                        state = state,
                        onCopy = { copy(it) },
                        onShare = { share(it) },
                        onCopyError = { copyError(it) },
                    )
                }
            }
        }
    }

    override fun onDismiss(dialog: android.content.DialogInterface) {
        super.onDismiss(dialog)
        if (activity?.isChangingConfigurations != true) viewModel.dismissOcrSheet()
    }

    private fun copy(text: String) {
        val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(null, text))
        Toast.makeText(requireContext(), R.string.log_copied, Toast.LENGTH_SHORT).show()
    }

    private fun copyError(error: Throwable) {
        val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(null, error.getCopyableErrorDetails()))
        Toast.makeText(requireContext(), R.string.error_copied, Toast.LENGTH_SHORT).show()
    }

    private fun share(text: String) {
        val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        startActivity(Intent.createChooser(intent, null))
    }

    companion object {
        const val TAG = "OcrSheet"
    }
}

@Composable
private fun OcrSheetContent(
    state: OcrSheetState,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
    onCopyError: (Throwable) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when (state) {
            OcrSheetState.Idle, OcrSheetState.Loading -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.padding(vertical = 24.dp),
            ) {
                CircularProgressIndicator()
                Text(stringResource(R.string.ocr_recognizing), style = MaterialTheme.typography.bodyLarge)
            }

            is OcrSheetState.Done -> DoneContent(state, onCopy, onShare)

            is OcrSheetState.Failed -> {
                val resources = androidx.compose.ui.platform.LocalContext.current.resources
                Text(
                    text = state.error.getDisplayMessage(resources),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error,
                )
                TextButton(onClick = { onCopyError(state.error) }) { Text(stringResource(R.string.copy)) }
            }
        }
    }
}

@Composable
private fun DoneContent(state: OcrSheetState.Done, onCopy: (String) -> Unit, onShare: (String) -> Unit) {
    Text(
        text = stringResource(if (state.translated) R.string.translated_text else R.string.extract_text),
        style = MaterialTheme.typography.titleMedium,
    )
    if (state.blocks.isEmpty()) {
        Text(stringResource(R.string.ocr_no_text), style = MaterialTheme.typography.bodyLarge)
        return
    }
    val listState = rememberLazyListState()
    LaunchedEffect(state.focusedNumber) {
        val target = (state.focusedNumber ?: return@LaunchedEffect) - 1
        if (target in state.blocks.indices) listState.animateScrollToItem(target)
    }
    SelectionContainer {
        LazyColumn(
            state = listState,
            modifier = Modifier.heightIn(max = 360.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            itemsIndexed(state.blocks) { index, block ->
                val focused = state.focusedNumber == index + 1
                Text(
                    text = "${index + 1}. " + if (state.translated) block.translatedText else block.originalText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (focused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = { onCopy(state.text) }) { Text(stringResource(R.string.copy)) }
        TextButton(onClick = { onShare(state.text) }) { Text(stringResource(R.string.share)) }
    }
}
