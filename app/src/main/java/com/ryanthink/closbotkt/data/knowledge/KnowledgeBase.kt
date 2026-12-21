package com.ryanthink.closbotkt.data.knowledge

interface KnowledgeBase {
    /**
     * Finds what the cellar knows about each of [queries]: one [WineContext] per query, in the same order. All the
     * queries are embedded together in one request, then each one is searched on its own, all at the same time. No
     * queries means no requests and an empty list. Any failure fails the whole call.
     */
    suspend fun contextFor(queries: List<String>): List<WineContext>

    suspend fun contextFor(query: String): WineContext = contextFor(listOf(query)).single()
}
