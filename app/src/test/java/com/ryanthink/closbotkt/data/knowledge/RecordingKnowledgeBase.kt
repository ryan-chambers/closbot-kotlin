package com.ryanthink.closbotkt.data.knowledge

/**
 * For tests: a [KnowledgeBase] that remembers what it was asked and answers every query with [context], or throws
 * [failure] when that is set. A single-query lookup arrives as a batch of one, because that is how the interface
 * implements it.
 */
class RecordingKnowledgeBase(
    var context: WineContext = WineContext(personalNotes = emptyList(), otherContext = emptyList()),
    var failure: Throwable? = null,
) : KnowledgeBase {

    /** One entry per call, holding the queries that call asked for together. */
    val batches = mutableListOf<List<String>>()

    /** Every query asked, across all the calls, in order. */
    val queries: List<String>
        get() = batches.flatten()

    override suspend fun contextFor(queries: List<String>): List<WineContext> {
        batches += queries
        failure?.let { throw it }
        return queries.map { context }
    }
}
