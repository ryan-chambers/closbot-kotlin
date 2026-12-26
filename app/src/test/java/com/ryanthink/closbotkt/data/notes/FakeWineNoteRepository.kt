package com.ryanthink.closbotkt.data.notes

import java.io.File
import kotlin.time.Clock

/**
 * For ViewModel tests: a [WineNoteRepository] backed by [FakeWineNoteDao], so it behaves like the real one (ids
 * assigned, newest first, [observeNotes] re-emitting) without a database.
 */
class FakeWineNoteRepository(clock: Clock = Clock.System) :
    WineNoteRepository by RoomWineNoteRepository(FakeWineNoteDao(), clock, PhotoStorage(File("photos")))
