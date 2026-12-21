package com.ryanthink.closbotkt.data.knowledge.pinecone

import com.ryanthink.closbotkt.data.knowledge.Embedder
import com.ryanthink.closbotkt.data.knowledge.KnowledgeBase
import com.ryanthink.closbotkt.data.knowledge.RagQueryResult
import com.ryanthink.closbotkt.data.knowledge.WineContext
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

class PineconeKnowledgeBase @Inject constructor(private val embedder: Embedder, private val api: PineconeApi) :
    KnowledgeBase {

    override suspend fun contextFor(queries: List<String>): List<WineContext> {
        val embeddings = embedder.embedAll(queries)
        // The searches run at the same time (a menu has dozens of wines, and one after another they add up to
        // seconds). The OkHttp client already runs at most five requests to one host at once, so there is no need
        // for a limit here. awaitAll gives the results in the order the searches were started, and if one fails the
        // scope cancels the others and rethrows, so a failure still fails the whole call, straight away.
        return coroutineScope { embeddings.map { async { singleQuery(it) } }.awaitAll() }
    }

    private suspend fun singleQuery(embeddings: List<Float>): WineContext {
        val response =
            api.query(
                QueryApiRequest(
                    vector = embeddings,
                    topK = 3,
                    includeMetadata = true,
                )
            )
        val (personalNotes, otherContext) =
            response.matches.partition { it.metadata.source.equals(PERSONAL_SOURCE, ignoreCase = true) }
        return WineContext(
            personalNotes = personalNotes.map { RagQueryResult(score = it.score, content = it.metadata.chunk) },
            // Other context says where it came from, when it knows; personal notes are the user's own, so they do not.
            otherContext =
                otherContext.map {
                    val source = it.metadata.source
                    val content = if (source == null) it.metadata.chunk else "${it.metadata.chunk} (Source: $source)"
                    RagQueryResult(score = it.score, content = content)
                },
        )
    }

    override suspend fun contextFor(query: String): WineContext {
        val embeddings = embedder.embed(query)
        return singleQuery(embeddings)
    }

    private companion object {
        /** The `source` metadata that marks a vector as one of the user's own notes. */
        const val PERSONAL_SOURCE = "My Notes"
    }
}
