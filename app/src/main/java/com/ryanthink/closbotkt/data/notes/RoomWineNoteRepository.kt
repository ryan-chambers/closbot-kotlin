package com.ryanthink.closbotkt.data.notes

import java.time.Clock
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomWineNoteRepository
@Inject
constructor(
    private val dao: WineNoteDao,
    private val clock: Clock,
    private val photoStorage: PhotoStorage,
) : WineNoteRepository {

    override fun observeNotes(): Flow<List<WineNote>> =
        dao.observeAll().map { entities -> entities.map(WineNoteEntity::toDomain) }

    override suspend fun getNote(id: Long): WineNote? = dao.getById(id)?.toDomain()

    override suspend fun addNote(note: NewWineNote): Long = dao.insert(note.toEntity(createdAt = clock.instant()))

    override suspend fun restoreNote(note: NewWineNote, createdAt: Instant): Long =
        dao.insert(note.toEntity(createdAt = createdAt))

    override suspend fun updateNote(note: WineNote) = dao.update(note.toEntity())

    override suspend fun deleteNote(note: WineNote) {
        dao.delete(note.toEntity())
        photoStorage.delete(note.photoFileName)
    }
}
