package com.ryanthink.closbotkt.feature.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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

    /** Asks the assistant to describe a bottle of wine based on its photo [source]. */
    fun onBottlePhotoPicked(source: String) {
        // TODO DRY?
        if (_uiState.value.isWaiting) {
            cameraFiles.discard(source)
            return
        }

        _uiState.update {
            it.copy(
                isWaiting = true,
                error = null,
            )
        }

        viewModelScope.launch {
            try {
                val bottleJpeg = photoEncoder.encode(source)
                // 1. OpenAI Service read wine bottle photo, use "read wine bottle prompt". Response
                // should have "WineBottleInfo" format
                // 2. parse response into string
                // 3. if burgundy focused:
                //  a) embed vector
                //  b) query pinecone
                //  c) retrieve vintage info (not built in this app yet)
                // 4. Invoke OpenAI with describe wine prompt
                _uiState.update {
                    it.copy(
                        messages =
                            it.messages +
                                ChatMessage(
                                    text = "Hey, great bottle you have there",
                                    sender = ChatSender.ASSISTANT,
                                )
                    )
                }
            } finally {
                _uiState.update {
                    it.copy(isWaiting = false)
                }
                cameraFiles.discard(source)
            }
        }
    }

    /**
     * Asks the assistant to recommend from the menu photo at [source] (a content URI as text), and adds its answer to
     * the conversation. Ignored while another request is in progress.
     */
    fun onMenuPhotoPicked(source: String) {
        if (_uiState.value.isWaiting) {
            cameraFiles.discard(source)
            return
        }

        _uiState.update {
            it.copy(
                isWaiting = true,
                error = null,
            )
        }

        viewModelScope.launch {
            try {
                val wineMenuJpeg = photoEncoder.encode(source)
                val recommendation = repository.recommendFromMenu(wineMenuJpeg)
                _uiState.update {
                    it.copy(messages = it.messages + ChatMessage(text = recommendation, sender = ChatSender.ASSISTANT))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: NoWinesOnMenuException) {
                Timber.e(e, "Menu recommendation failed")
                _uiState.update {
                    it.copy(error = ChatError.NO_WINES_ON_MENU)
                }
            } catch (e: Exception) {
                Timber.e(e)
                _uiState.update {
                    it.copy(error = ChatError.SOMETHING_WENT_WRONG)
                }
            } finally {
                _uiState.update {
                    it.copy(isWaiting = false)
                }
                cameraFiles.discard(source)
            }
        }
    }

    /**
     * Prepares a file for the camera and returns its URI for the screen to launch the camera with. Works like
     * `AddNoteViewModel.onTakePhotoRequested`, including keeping the target in the [SavedStateHandle].
     */
    fun onTakeMenuPhotoRequested(): String {
        savedStateHandle.remove<String>(PENDING_CAMERA_TARGET)?.let(cameraFiles::discard)
        val target = cameraFiles.createTarget()
        savedStateHandle[PENDING_CAMERA_TARGET] = target
        return target
    }

    /** The camera's answer: [taken] is false if the user backed out without taking a photo. */
    fun onMenuPhotoTaken(taken: Boolean) {
        val target = savedStateHandle.remove<String>(PENDING_CAMERA_TARGET) ?: return
        if (taken) onMenuPhotoPicked(target) else cameraFiles.discard(target)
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
