package com.ryanthink.closbotkt.data.assistant

import kotlinx.coroutines.CompletableDeferred

/** For ViewModel tests: a label reader whose answer, failure and timing the test controls. */
class StubLabelReader : WineAssistantRepository by FakeWineAssistantRepository() {
    /** The photos sent to be read, as text. */
    val photos = mutableListOf<String>()

    var labels = listOf("Chablis", "2019")

    /** When set, reading throws it. */
    var failure: Exception? = null

    /** When set, reading waits until the test completes it. */
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun readLabels(photo: ByteArray): List<String> {
        photos += photo.decodeToString()
        gate?.await()
        failure?.let { throw it }
        return labels
    }
}
