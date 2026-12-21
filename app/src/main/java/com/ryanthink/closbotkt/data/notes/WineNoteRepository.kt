package com.ryanthink.closbotkt.data.notes

import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow

interface WineNoteRepository {

    /** All notes, newest first. Re-emits whenever a note is added, changed or removed. */
    fun observeNotes(): Flow<List<WineNote>>

    /** Returns the note with [id], or null if there is none (for instance, it was just deleted). */
    suspend fun getNote(id: Long): WineNote?

    /** Saves [note] and returns the id it was given. */
    suspend fun addNote(note: NewWineNote): Long

    /**
     * Saves [note] with the given [createdAt] instead of the time now, and returns the id it was given. For putting a
     * note back from a backup: the note keeps the time it was first made, and a new id of its own. It does not touch
     * the photo file.
     */
    suspend fun restoreNote(note: NewWineNote, createdAt: Instant): Long

    suspend fun updateNote(note: WineNote)

    suspend fun deleteNote(note: WineNote)
}
