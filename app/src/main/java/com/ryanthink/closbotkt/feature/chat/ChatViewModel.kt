package com.ryanthink.closbotkt.feature.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ryanthink.closbotkt.data.assistant.CouldNotIdentifyBottleException
import com.ryanthink.closbotkt.data.assistant.NoWinesOnMenuException
import com.ryanthink.closbotkt.data.assistant.WineAssistantRepository
import com.ryanthink.closbotkt.data.menu.PhotoEncoder
import com.ryanthink.closbotkt.data.notes.CameraPhotoFiles
import com.ryanthink.closbotkt.data.settings.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber

@HiltViewModel
class ChatViewModel
@Inject
constructor(
    private val repository: WineAssistantRepository,
    private val settings: SettingsRepository,
    private val photoEncoder: PhotoEncoder,
    private val cameraFiles: CameraPhotoFiles,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            settings.burgundyFocus.collect { enabled ->
                _uiState.update { it.copy(burgundyFocus = enabled) }
            }
        }
    }

    fun onBurgundyFocusChange(enabled: Boolean) {
        viewModelScope.launch {
            settings.setBurgundyFocus(enabled)
        }
    }

    fun onSendMessage(text: String) {
        val message = text.trim()
        if (message.isEmpty() || _uiState.value.isWaiting) return

        _uiState.update {
            it.copy(
                messages = it.messages + ChatMessage(message, ChatSender.USER),
                isWaiting = true,
                error = null,
            )
        }

        viewModelScope.launch {
            var replyStarted = false
            repository
                .invokeChat(message)
                .catch {
                    Timber.e(it, "Caught exception invoking chat")
                    _uiState.update { state -> state.copy(isWaiting = false, error = ChatError.SOMETHING_WENT_WRONG) }
                }
                .collect { reply ->
                    _uiState.update { it.withAssistantReply(reply, replace = replyStarted) }
                    replyStarted = true
                }
            _uiState.update { it.copy(isWaiting = false) }
        }
    }

    /**
     * Asks the assistant to describe the bottle of wine in the photo at [source] (a content URI as text), and adds its
     * answer to the conversation. Ignored while another request is in progress.
     */
    fun onBottlePhotoPicked(source: String) = onPhotoPicked(source, repository::describeWineBottle)

    /**
     * Asks the assistant to recommend from the menu photo at [source] (a content URI as text), and adds its answer to
     * the conversation. Ignored while another request is in progress.
     */
    fun onMenuPhotoPicked(source: String) = onPhotoPicked(source, repository::recommendFromMenu)

    /**
     * Encodes the photo at [source], sends it with [ask] and adds the answer to the conversation. The photo is always
     * discarded afterwards (it may be a file the camera took). A failure becomes an error for the screen to show.
     */
    private fun onPhotoPicked(source: String, ask: suspend (ByteArray) -> String) {
        if (_uiState.value.isWaiting) {
            cameraFiles.discard(source)
            return
        }

        _uiState.update { it.copy(isWaiting = true, error = null) }

        viewModelScope.launch {
            try {
                val reply = ask(photoEncoder.encode(source))
                _uiState.update { it.copy(messages = it.messages + ChatMessage(reply, ChatSender.ASSISTANT)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Photo request failed")
                _uiState.update { it.copy(error = e.toChatError()) }
            } finally {
                _uiState.update { it.copy(isWaiting = false) }
                cameraFiles.discard(source)
            }
        }
    }

    private fun Exception.toChatError() =
        when (this) {
            is NoWinesOnMenuException -> ChatError.NO_WINES_ON_MENU
            is CouldNotIdentifyBottleException -> ChatError.WINE_BOTTLE_NOT_READ
            else -> ChatError.SOMETHING_WENT_WRONG
        }

    /**
     * Prepares a file for the camera and returns its URI for the screen to launch the camera with. Works like
     * `AddNoteViewModel.onTakePhotoRequested`, including keeping the target in the [SavedStateHandle].
     */
    fun onTakeMenuPhotoRequested(): String = createCameraTarget()

    /** Like [onTakeMenuPhotoRequested], for a photo of a bottle. */
    fun onTakeBottlePhotoRequested(): String = createCameraTarget()

    /** The camera's answer for a menu: [taken] is false if the user backed out without taking a photo. */
    fun onMenuPhotoTaken(taken: Boolean) = onPhotoTaken(taken, ::onMenuPhotoPicked)

    /** The camera's answer for a bottle: [taken] is false if the user backed out without taking a photo. */
    fun onBottlePhotoTaken(taken: Boolean) = onPhotoTaken(taken, ::onBottlePhotoPicked)

    // Only one camera can be open at a time, so the menu and the bottle share the one pending target.
    private fun createCameraTarget(): String {
        savedStateHandle.remove<String>(PENDING_CAMERA_TARGET)?.let(cameraFiles::discard)
        val target = cameraFiles.createTarget()
        savedStateHandle[PENDING_CAMERA_TARGET] = target
        return target
    }

    private fun onPhotoTaken(taken: Boolean, onPhoto: (String) -> Unit) {
        val target = savedStateHandle.remove<String>(PENDING_CAMERA_TARGET) ?: return
        if (taken) onPhoto(target) else cameraFiles.discard(target)
    }

    private fun ChatUiState.withAssistantReply(reply: String, replace: Boolean): ChatUiState {
        val assistantMessage = ChatMessage(reply, ChatSender.ASSISTANT)
        val history = if (replace) messages.dropLast(1) else messages
        return copy(messages = history + assistantMessage)
    }

    private companion object {
        const val PENDING_CAMERA_TARGET = "pending_camera_target"
    }
}
