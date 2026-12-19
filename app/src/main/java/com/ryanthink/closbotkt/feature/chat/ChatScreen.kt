package com.ryanthink.closbotkt.feature.chat

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.TakePicture
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.model.rememberMarkdownState
import com.ryanthink.closbotkt.R

/** Stateful entry point: connects [ChatContent] to its [ChatViewModel]. */
@Composable
fun ChatScreen(
    modifier: Modifier = Modifier,
    viewModel: ChatViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val pickMenuPhoto = rememberPhotoPicker(viewModel::onMenuPhotoPicked)
    val takeMenuPhoto = rememberCamera(viewModel::onTakeMenuPhotoRequested, viewModel::onMenuPhotoTaken)
    val pickBottlePhoto = rememberPhotoPicker(viewModel::onBottlePhotoPicked)
    val takeBottlePhoto = rememberCamera(viewModel::onTakeBottlePhotoRequested, viewModel::onBottlePhotoTaken)

    ChatContent(
        state = state,
        onSendMessage = viewModel::onSendMessage,
        onBurgundyFocusChange = viewModel::onBurgundyFocusChange,
        onPickMenuPhoto = pickMenuPhoto,
        onTakeMenuPhoto = takeMenuPhoto,
        onPickBottlePhoto = pickBottlePhoto,
        onTakeBottlePhoto = takeBottlePhoto,
        modifier = modifier,
    )
}

/**
 * Returns a function that opens the photo library, and calls [onPicked] with the chosen photo (a content URI as text).
 * Nothing is called if the user backs out.
 */
@Composable
private fun rememberPhotoPicker(onPicked: (String) -> Unit): () -> Unit {
    val picker =
        rememberLauncherForActivityResult(PickVisualMedia()) { uri -> if (uri != null) onPicked(uri.toString()) }
    return { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
}

/**
 * Returns a function that opens the camera. [createTarget] makes the file for the photo (its URI as text), and
 * [onTaken] is told whether the user took a photo or backed out.
 */
@Composable
private fun rememberCamera(createTarget: () -> String, onTaken: (Boolean) -> Unit): () -> Unit {
    val camera = rememberLauncherForActivityResult(TakePicture(), onTaken)
    return { camera.launch(createTarget().toUri()) }
}

/** Stateless chat UI: renders [state] and reports the user's intent through [onSendMessage]. */
@Composable
fun ChatContent(
    state: ChatUiState,
    onSendMessage: (String) -> Unit,
    onBurgundyFocusChange: (Boolean) -> Unit,
    onPickMenuPhoto: () -> Unit,
    onTakeMenuPhoto: () -> Unit,
    onPickBottlePhoto: () -> Unit,
    onTakeBottlePhoto: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // The draft is UI element state, not screen state, so it stays here rather than in the ViewModel.
    var draft by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()

    // Index of the last row: the greeting, then each message, then the waiting indicator if shown.
    val lastIndex = state.messages.size + if (state.isWaiting) 1 else 0
    LaunchedEffect(lastIndex) { listState.animateScrollToItem(lastIndex) }

    Column(modifier = modifier.fillMaxSize().imePadding()) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .toggleable(value = state.burgundyFocus, role = Role.Switch, onValueChange = onBurgundyFocusChange),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.chat_burgundy_focus))
            Spacer(Modifier.width(8.dp))
            // The row above handles the click, so this only displays the state; a second handler would make two
            // toggles.
            Switch(checked = state.burgundyFocus, onCheckedChange = null)
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { MessageBubble(stringResource(R.string.chat_greeting), ChatSender.ASSISTANT) }
            items(state.messages) { message -> MessageBubble(message.text, message.sender) }
            if (state.isWaiting) {
                item { CircularProgressIndicator(modifier = Modifier.padding(8.dp)) }
            }
        }

        state.error?.let { error ->
            Text(
                text =
                    stringResource(
                        when (error) {
                            ChatError.SOMETHING_WENT_WRONG -> R.string.chat_error
                            ChatError.NO_WINES_ON_MENU -> R.string.chat_error_no_wines
                            ChatError.WINE_BOTTLE_NOT_READ -> R.string.chat_wine_bottle_not_read
                        }
                    ),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }

        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            placeholder = { Text(stringResource(R.string.chat_input_hint)) },
            keyboardOptions =
                KeyboardOptions(
                    imeAction = ImeAction.Send,
                    capitalization = KeyboardCapitalization.Sentences,
                ),
            keyboardActions =
                KeyboardActions(
                    onSend = {
                        if (draft.isNotBlank() && !state.isWaiting) {
                            onSendMessage(draft)
                            draft = ""
                        }
                    }
                ),
            trailingIcon = {
                Row {
                    PhotoSourceButton(
                        icon = R.drawable.ic_wine_bottle,
                        contentDescription = R.string.chat_analyze_bottle,
                        enabled = !state.isWaiting,
                        onTakePhoto = onTakeBottlePhoto,
                        onChoosePhoto = onPickBottlePhoto,
                    )

                    PhotoSourceButton(
                        icon = R.drawable.ic_wine_menu,
                        contentDescription = R.string.chat_read_menu,
                        enabled = !state.isWaiting,
                        onTakePhoto = onTakeMenuPhoto,
                        onChoosePhoto = onPickMenuPhoto,
                    )
                }
            },
        )
    }
}

@Composable
private fun PhotoSourceButton(
    icon: Int,
    contentDescription: Int,
    enabled: Boolean,
    onTakePhoto: () -> Unit,
    onChoosePhoto: () -> Unit,
) {
    var dropdownExpanded by rememberSaveable { mutableStateOf(false) }
    Box {
        IconButton(onClick = { dropdownExpanded = true }, enabled = enabled) {
            Icon(
                painterResource(icon),
                contentDescription = stringResource(contentDescription),
            )
        }
        DropdownMenu(
            expanded = dropdownExpanded,
            onDismissRequest = { dropdownExpanded = false },
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.chat_menu_take_photo)) },
                onClick = {
                    dropdownExpanded = false
                    onTakePhoto()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.chat_menu_choose_photo)) },
                onClick = {
                    dropdownExpanded = false
                    onChoosePhoto()
                },
            )
        }
    }
}

@Composable
private fun MessageBubble(text: String, sender: ChatSender) {
    val isUser = sender == ChatSender.USER
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color =
                if (isUser) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            if (isUser) {
                Text(text = text, modifier = Modifier.padding(12.dp))
            } else {
                val markdownState = rememberMarkdownState(text)
                Markdown(markdownState, modifier = Modifier.padding(12.dp))
            }
        }
    }
}
