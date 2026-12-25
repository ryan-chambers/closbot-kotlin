package com.ryanthink.closbotkt.feature.backup

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.ryanthink.closbotkt.R
import com.ryanthink.closbotkt.ui.theme.ClosBotTheme
import timber.log.Timber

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
    // 1. Whether the menu is open is the menu's own business, so keep it here:
    var expanded by rememberSaveable { mutableStateOf(false) }
    // 2. An IconButton (onClick opens the menu) holding Icon(Icons.Default.MoreVert, contentDescription = ...).
    //    The description is what a screen reader says and what a test finds the button by: add a string such as
    //    "More options".
    IconButton(onClick = { expanded = true }) {
        Icon(
            Icons.Default.MoreVert,
            // TODO
            contentDescription = stringResource(R.string.chat_analyze_bottle),
        )
    }
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = { expanded = false },
    ) {
        DropdownMenuItem(
            onClick = { Timber.i("TODO dropdown 1 clicked") },
            text = { Text("TODO") },
        )
    }
    // 3. A DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) with two DropdownMenuItems,
    //    "Back up notes" and "Restore notes" (strings again). Each onClick closes the menu first, then calls its
    //    callback. Pass `enabled` to the items.
    //
    // The button and the menu go in one Box, which is what the menu positions itself against.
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
    // 1. While state.isWorking: a LinearProgressIndicator(Modifier.fillMaxWidth()).
    //
    // 2. When state.result is not null: an AlertDialog with an "OK" button, whose onClick and onDismissRequest both
    //    call onResultShown. A dialog rather than a snackbar, because "your backup failed" must not slip by.
    //
    // 3. The message comes from a `when (result)` over BackupResult. With no `else` branch the compiler tells you if
    //    a new kind of result has no message. For the counts, `pluralStringResource` handles "1 note" / "2 notes";
    //    mention missing photos and rejected notes only when they are above zero.
}

// Add a @Preview or two: the menu, and BackupStatus(BackupUiState(result = BackupResult.BackupFailed), {}).
