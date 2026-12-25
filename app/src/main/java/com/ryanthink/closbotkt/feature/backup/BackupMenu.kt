package com.ryanthink.closbotkt.feature.backup

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.ryanthink.closbotkt.R
import com.ryanthink.closbotkt.data.backup.ExportSummary
import com.ryanthink.closbotkt.ui.theme.ClosBotTheme

/*
 * The backup parts of the screen. Both are stateless (values and callbacks in, no ViewModel), so they can be previewed
 * and tested, and so the Gallery doesn't crash while BackupViewModel is still all TODOs.
 */

/**
 * The ⋮ button and its menu, for the `actions` of the Gallery's top bar.
 *
 * [enabled] is false while a backup or restore is under way.
 */
@Composable
fun BackupMenu(enabled: Boolean, onBackUp: () -> Unit, onRestore: () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }

    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                Icons.Default.MoreVert,
                contentDescription = stringResource(R.string.gallery_import_export),
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuItem(
                onClick = {
                    expanded = false
                    onRestore()
                },
                text = { Text(stringResource(R.string.gallery_import)) },
            )
            DropdownMenuItem(
                onClick = {
                    expanded = false
                    onBackUp()
                },
                text = { Text(stringResource(R.string.gallery_export)) },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Preview(showBackground = true)
@Composable
private fun BackupMenuPreview() {
    ClosBotTheme {
        TopAppBar(
            title = { Text(stringResource(R.string.gallery_title)) },
            actions = { BackupMenu(enabled = true, onBackUp = {}, onRestore = {}) },
        )
    }
}

/** What the user is told about a backup or restore: that it is running, and then how it ended. */
@Composable
fun BackupStatus(state: BackupUiState, onResultShown: () -> Unit) {
    if (state.isWorking) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    } else if (state.result != null) {
        AlertDialog(
            onDismissRequest = onResultShown,
            title = { Text(stringResource(R.string.gallery_import_export_finished)) },
            text = { Text(stringResource(R.string.edit_note_delete_title)) },
            confirmButton = {
                TextButton(onClick = onResultShown) {
                    Text(stringResource(R.string.gallery_close))
                }
            },
        )
    }

    // 3. The message comes from a `when (result)` over BackupResult. With no `else` branch the compiler tells you if
    //    a new kind of result has no message. For the counts, `pluralStringResource` handles "1 note" / "2 notes";
    //    mention missing photos and rejected notes only when they are above zero.
}

@Preview(showBackground = true)
@Composable
private fun BackupStatusIsWorking() {
    ClosBotTheme {
        BackupStatus(
            state = BackupUiState(isWorking = true),
            onResultShown = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun BackupStatusResult() {
    ClosBotTheme {
        BackupStatus(
            state =
                BackupUiState(
                    isWorking = false,
                    result = BackupResult.BackedUp(summary = ExportSummary(notes = 3, photos = 3, missingPhotos = 0)),
                ),
            onResultShown = {},
        )
    }
}
