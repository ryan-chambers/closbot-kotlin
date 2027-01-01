package com.ryanthink.closbotkt.feature.notes

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ryanthink.closbotkt.app.EditNoteRoute
import com.ryanthink.closbotkt.data.assistant.WineAssistantRepository
import com.ryanthink.closbotkt.data.menu.PhotoEncoder
import com.ryanthink.closbotkt.data.notes.PhotoStorage
import com.ryanthink.closbotkt.data.notes.WineNote
import com.ryanthink.closbotkt.data.notes.WineNoteRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber

@HiltViewModel
class EditNoteViewModel
@Inject
constructor(
    private val repository: WineNoteRepository,
    private val photoStorage: PhotoStorage,
    private val wineAssistant: WineAssistantRepository,
    private val photoEncoder: PhotoEncoder,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    private val noteId: Long = checkNotNull(savedStateHandle.get<Long>(EditNoteRoute::noteId.name))

    private var note: WineNote? = null

    private val _uiState = MutableStateFlow<EditNoteUiState>(EditNoteUiState.Loading)
    val uiState: StateFlow<EditNoteUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val repoNote = repository.getNote(noteId)
            if (repoNote == null) {
                _uiState.update { EditNoteUiState.NotFound }
            } else {
                note = repoNote
                _uiState.update {
                    EditNoteUiState.Editing(
                        photoFileName = repoNote.photoFileName,
                        details = repoNote.details,
                        labelsText = formatLabels(repoNote.labels),
                    )
                }
            }
        }
    }

    fun onDetailsChange(newDetails: String) = editing { it.copy(details = newDetails) }

    fun onLabelsChange(newLabels: String) = editing { it.copy(labelsText = newLabels, labelError = null) }

    fun onSave() {
        val current = note ?: return
        val form = _uiState.value
        if (form is EditNoteUiState.Editing) {
            if (!form.isBusy) {
                editing { it.copy(isBusy = true) }

                viewModelScope.launch {
                    repository.updateNote(
                        current.copy(
                            details = form.details.trim(),
                            labels = parseLabels(form.labelsText),
                        )
                    )

                    editing { it.copy(hasError = false, isBusy = false, isFinished = true) }
                }
            }
        }
    }

    fun onDeleteConfirmed() {
        val current = note ?: return
        val form = _uiState.value
        if (form is EditNoteUiState.Editing) {
            if (!form.isBusy) {
                viewModelScope.launch {
                    editing { it.copy(isBusy = true, hasError = false) }

                    try {
                        repository.deleteNote(current)
                        editing { it.copy(isBusy = false, isFinished = true) }
                    } catch (e: IOException) {
                        editing { it.copy(hasError = true, isBusy = false) }
                        Timber.e(e)
                    }
                }
            }
        }
    }

    fun onFinishedHandled() = editing { it.copy(isFinished = false) }

    /** Reads labels from the note's photo and adds them to what is already in the field. */
    fun onAutoDetectLabels() {
        val form = _uiState.value as? EditNoteUiState.Editing ?: return
        val photo = fileForPhoto() ?: return
        if (form.isBusy) return

        editing { it.copy(isBusy = true, isDetectingLabels = true, hasError = false, labelError = null) }
        viewModelScope.launch {
            try {
                val detected = wineAssistant.readLabels(photoEncoder.encode(photo.toURI().toString()))
                editing {
                    it.copy(
                        labelsText = addLabels(it.labelsText, detected),
                        isBusy = false,
                        isDetectingLabels = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "Auto-detecting labels failed")
                editing {
                    it.copy(labelError = e.toLabelDetectionError(), isBusy = false, isDetectingLabels = false)
                }
            }
        }
    }

    fun fileForPhoto(): File? {
        val current = note ?: return null
        return photoStorage.fileFor(current.photoFileName)
    }

    private fun editing(change: (EditNoteUiState.Editing) -> EditNoteUiState.Editing) = _uiState.update { state ->
        if (state is EditNoteUiState.Editing) change(state) else state
    }
}
