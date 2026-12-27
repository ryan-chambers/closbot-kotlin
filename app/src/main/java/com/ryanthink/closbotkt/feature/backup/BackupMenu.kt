package com.ryanthink.closbotkt.feature.backup

import androidx.annotation.PluralsRes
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.ryanthink.closbotkt.R
import com.ryanthink.closbotkt.data.backup.ExportSummary
import com.ryanthink.closbotkt.data.backup.RestoreSummary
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
                enabled = enabled,
                onClick = {
                    expanded = false
                    onRestore()
                },
                text = { Text(stringResource(R.string.gallery_import)) },
            )
            DropdownMenuItem(
                enabled = enabled,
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
    // A local val, so that Kotlin can smart cast it from BackupResult? to BackupResult.
    val result = state.result
    if (state.isWorking) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
    } else if (result != null) {
        AlertDialog(
            onDismissRequest = onResultShown,
            title = { Text(resultTitle(result)) },
            text = { Text(resultMessage(result)) },
            confirmButton = {
                TextButton(onClick = onResultShown) { Text(stringResource(R.string.gallery_close)) }
            },
        )
    }
}

@Composable
private fun resultTitle(result: BackupResult): String =
    stringResource(
        when (result) {
            is BackupResult.BackedUp,
            BackupResult.BackupFailed -> R.string.gallery_export
            is BackupResult.Restored,
            BackupResult.NotABackup,
            BackupResult.RestoreFailed -> R.string.gallery_import
        }
    )

/** One sentence for what happened, then one for each thing the user should know about, if any. */
@Composable
private fun resultMessage(result: BackupResult): String =
    when (result) {
        is BackupResult.BackedUp -> {
            val summary = result.summary
            listOfNotNull(
                    countMessage(R.plurals.backup_exported, summary.notes),
                    countMessage(R.plurals.backup_without_photo, summary.missingPhotos).takeIf {
                        summary.missingPhotos > 0
                    },
                )
                .joinToString(" ")
        }
        is BackupResult.Restored -> {
            val summary = result.summary
            listOfNotNull(
                    countMessage(R.plurals.backup_imported, summary.restored),
                    countMessage(R.plurals.backup_already_present, summary.alreadyPresent).takeIf {
                        summary.alreadyPresent > 0
                    },
                    countMessage(R.plurals.backup_photos_recovered, summary.recoveredPhotos).takeIf {
                        summary.recoveredPhotos > 0
                    },
                    countMessage(R.plurals.backup_without_photo, summary.missingPhotos).takeIf {
                        summary.missingPhotos > 0
                    },
                    countMessage(R.plurals.backup_rejected, summary.rejected).takeIf { summary.rejected > 0 },
                )
                .joinToString(" ")
        }
        BackupResult.BackupFailed -> stringResource(R.string.backup_export_failed)
        BackupResult.NotABackup -> stringResource(R.string.backup_not_a_backup)
        BackupResult.RestoreFailed -> stringResource(R.string.backup_import_failed)
    }

/** A plural string whose only argument is the count that picks it. */
@Composable private fun countMessage(@PluralsRes id: Int, count: Int): String = pluralStringResource(id, count, count)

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

/**
 * The result dialog, holding its own state so that it can be closed when a preview is run on a phone. In the app,
 * BackupViewModel holds this state.
 */
@Composable
private fun ClosableBackupStatus(result: BackupResult) {
    var state by remember { mutableStateOf(BackupUiState(result = result)) }
    ClosBotTheme { BackupStatus(state = state, onResultShown = { state = state.copy(result = null) }) }
}

@Preview(showBackground = true)
@Composable
private fun BackupStatusResult() {
    ClosableBackupStatus(BackupResult.BackedUp(ExportSummary(notes = 3, photos = 3, missingPhotos = 0)))
}

@Preview(showBackground = true)
@Composable
private fun BackupStatusRestoredWithProblems() {
    ClosableBackupStatus(
        BackupResult.Restored(RestoreSummary(restored = 1, alreadyPresent = 4, missingPhotos = 1, rejected = 2))
    )
}
