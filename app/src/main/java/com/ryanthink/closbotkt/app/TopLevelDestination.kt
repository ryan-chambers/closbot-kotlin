package com.ryanthink.closbotkt.app

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import com.ryanthink.closbotkt.R

/** The destinations shown in the bottom bar. Edit note is reached from the gallery, so it is not one. */
enum class TopLevelDestination(
    val route: Any,
    @StringRes val labelRes: Int,
    // A function, because loading a drawable resource (the chat icon) needs a composition.
    val icon: @Composable () -> ImageVector,
) {
    Chat(ChatRoute, R.string.nav_chat, { ImageVector.vectorResource(R.drawable.ic_chat_wine) }),
    AddNote(AddNoteRoute, R.string.nav_add_note, { Icons.Default.Add }),
    Gallery(GalleryRoute, R.string.nav_gallery, { Icons.AutoMirrored.Filled.List }),
    Vintage(VintageRoute, R.string.nav_vintage, { Icons.Default.DateRange }),
}
