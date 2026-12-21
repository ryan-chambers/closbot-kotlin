package com.ryanthink.closbotkt.data.knowledge

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import com.ryanthink.closbotkt.data.knowledge.pinecone.PineconeApi
import com.ryanthink.closbotkt.data.knowledge.pinecone.PineconeAuthInterceptor
import com.ryanthink.closbotkt.data.knowledge.pinecone.PineconeKnowledgeBase
import java.util.concurrent.atomic.AtomicInteger
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Retrofit

/**
 * Specifies [PineconeKnowledgeBase]: find what the cellar already knows about a question.
 *
 * Pinecone holds two kinds of text in one index: the user's own tasting notes (source "My Notes") and reference
 * material from elsewhere. The assistant treats them differently, so the lookup splits them apart.
 *
 * The contract the tests assume:
 * - `KnowledgeBase.contextFor(query: String): WineContext`
 * - `WineContext(personalNotes: List<RagQueryResult>, otherContext: List<RagQueryResult>)`
 * - `RagQueryResult(content: String, score: Float)`
 * - `PineconeKnowledgeBase(embedder: Embedder, api: PineconeApi)`
 * - `PineconeAuthInterceptor(apiKey: String)`, `PineconeApi` with a `POST query` call (the base URL is the index host)
 */
class PineconeKnowledgeBaseTest {

    /** Hands back [vectorFor] each text and remembers what it was asked to embed: [batches] has one entry per call. */
    private class FakeEmbedder(private val vectorFor: (String) -> List<Float>) : Embedder {
        val batches = mutableListOf<List<String>>()
        val embedded: List<String>
            get() = batches.flatten()

        override suspend fun embedAll(texts: List<String>): List<List<Float>> {
            batches += texts
            return texts.map(vectorFor)
        }
    }

    private val server = MockWebServer()
    // "Meursault" gets a vector of its own so a test can tell which question each search was for.
    private val embedder = FakeEmbedder { text ->
        if (text == "Meursault") listOf(0.75f, 0.125f) else listOf(0.5f, 0.25f)
    }
    private lateinit var knowledge: PineconeKnowledgeBase

    @Before
    fun setUp() {
        server.start()
        val json = Json { ignoreUnknownKeys = true }
        val client = OkHttpClient.Builder().addInterceptor(PineconeAuthInterceptor(apiKey = "pc-key")).build()
        val retrofit =
            Retrofit.Builder()
                .baseUrl(server.url("/"))
                .client(client)
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build()
        knowledge = PineconeKnowledgeBase(embedder, retrofit.create(PineconeApi::class.java))
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun match(id: String, score: Double, chunk: String, source: String) =
        """{"id":"$id","score":$score,"metadata":{"chunk":"$chunk","source":"$source"}}"""

    // The real response also has "namespace" and "usage"; only "matches" matters here.
    private fun enqueueMatches(vararg matches: String) {
        server.enqueue(MockResponse().setBody("""{"matches":[${matches.joinToString(",")}]}"""))
    }

    /**
     * Answers each search by looking at its vector, so what a question gets back does not depend on which search
     * reaches the server first (the searches for several questions run at the same time). It also counts how many
     * searches the server is working on at once, and can make some of them slow.
     */
    private class SearchDispatcher(private val reply: (vector: List<Float>) -> Reply) : Dispatcher() {
        class Reply(val response: MockResponse, val delayMillis: Long = 0)

        private val inFlight = AtomicInteger()

        /** The most searches that were being answered at the same moment. */
        val mostAtOnce = AtomicInteger()

        override fun dispatch(request: RecordedRequest): MockResponse {
            // A copy, so the body is still there if a test takes the request afterwards.
            val vector =
                Json.parseToJsonElement(request.body.clone().readUtf8()).jsonObject.getValue("vector").jsonArray.map {
                    it.jsonPrimitive.content.toFloat()
                }
            mostAtOnce.accumulateAndGet(inFlight.incrementAndGet()) { a, b -> maxOf(a, b) }
            try {
                val reply = reply(vector)
                Thread.sleep(reply.delayMillis)
                return reply.response
            } finally {
                inFlight.decrementAndGet()
            }
        }
    }

    private fun matches(vararg matches: String, delayMillis: Long = 0) =
        SearchDispatcher.Reply(
            MockResponse().setBody("""{"matches":[${matches.joinToString(",")}]}"""),
            delayMillis,
        )

    private fun failure(code: Int = 500) =
        SearchDispatcher.Reply(MockResponse().setResponseCode(code).setBody("""{"message":"oops"}"""))

    /** The vectors [FakeEmbedder] gives "Chablis" and "Meursault", so a dispatcher can tell the searches apart. */
    private val chablisVector = listOf(0.5f, 0.25f)
    private val meursaultVector = listOf(0.75f, 0.125f)

    @Test
    fun `searches with the embedded question`() = runTest {
        enqueueMatches()

        knowledge.contextFor("Which Chablis do I like?")

        assertEquals(listOf("Which Chablis do I like?"), embedder.embedded)
    }

    @Test
    fun `posts the vector to the query endpoint with the key and API version`() = runTest {
        enqueueMatches()

        knowledge.contextFor("Which Chablis do I like?")

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/query", request.path)
        assertEquals("pc-key", request.getHeader("Api-Key"))
        assertEquals("2025-01", request.getHeader("X-Pinecone-API-Version"))
        val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals(JsonArray(listOf(JsonPrimitive(0.5), JsonPrimitive(0.25))), body.getValue("vector").jsonArray)
        // Both are sent explicitly. The Json instance does not encode default values, so a property that
        // relies on its default would silently be left out and Pinecone would return no metadata.
        assertEquals(3, body.getValue("topK").jsonPrimitive.int)
        assertEquals(true, body.getValue("includeMetadata").jsonPrimitive.boolean)
    }

    @Test
    fun `separates personal notes from other context`() = runTest {
        enqueueMatches(
            match("1", 0.75, "Loved the minerality", "My Notes"),
            match("2", 0.5, "Chablis is steely", "Wine Folly"),
        )

        val context = knowledge.contextFor("Chablis")

        assertEquals(listOf(RagQueryResult(content = "Loved the minerality", score = 0.75f)), context.personalNotes)
        // Other context says where it came from; personal notes are the user's own, so they do not.
        assertEquals(
            listOf(RagQueryResult(content = "Chablis is steely (Source: Wine Folly)", score = 0.5f)),
            context.otherContext,
        )
    }

    @Test
    fun `recognises personal notes whatever the case of the source`() = runTest {
        enqueueMatches(match("1", 0.75, "Loved it", "MY NOTES"), match("2", 0.5, "Tart", "my notes"))

        val context = knowledge.contextFor("Chablis")

        assertEquals(listOf("Loved it", "Tart"), context.personalNotes.map { it.content })
        assertEquals(emptyList<RagQueryResult>(), context.otherContext)
    }

    @Test
    fun `keeps the order Pinecone returned within each group`() = runTest {
        enqueueMatches(
            match("1", 0.75, "first note", "My Notes"),
            match("2", 0.5, "first other", "Guide"),
            match("3", 0.25, "second note", "My Notes"),
            match("4", 0.125, "second other", "Guide"),
        )

        val context = knowledge.contextFor("Chablis")

        assertEquals(listOf("first note", "second note"), context.personalNotes.map { it.content })
        assertEquals(
            listOf("first other (Source: Guide)", "second other (Source: Guide)"),
            context.otherContext.map { it.content },
        )
    }

    // Found by the live test: some vectors in the real index have no "source".
    @Test
    fun `keeps a match with no source as other context without naming one`() = runTest {
        enqueueMatches(
            """{"id":"1","score":0.75,"metadata":{"chunk":"Steely"}}""",
            """{"id":"2","score":0.5,"metadata":{"chunk":"Tart","source":null}}""",
        )

        val context = knowledge.contextFor("Chablis")

        assertEquals(emptyList<RagQueryResult>(), context.personalNotes)
        assertEquals(
            listOf(RagQueryResult(content = "Steely", score = 0.75f), RagQueryResult(content = "Tart", score = 0.5f)),
            context.otherContext,
        )
    }

    @Test
    fun `returns an empty context when nothing matches`() = runTest {
        enqueueMatches()

        val context = knowledge.contextFor("Chablis")

        assertEquals(WineContext(personalNotes = emptyList(), otherContext = emptyList()), context)
    }

    @Test
    fun `lets an HTTP error through`() {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"message":"bad key"}"""))

        val error = assertThrows(HttpException::class.java) { runBlocking { knowledge.contextFor("x") } }

        assertEquals(401, error.code())
    }

    // --- Several questions at once: one embedding request, then one search each, all at the same time ---

    @Test
    fun `embeds all the questions together`() = runTest {
        enqueueMatches()
        enqueueMatches()

        knowledge.contextFor(listOf("Chablis", "Meursault"))

        assertEquals(listOf(listOf("Chablis", "Meursault")), embedder.batches)
    }

    @Test
    fun `searches once for each question, with that question's vector`() = runTest {
        enqueueMatches()
        enqueueMatches()

        knowledge.contextFor(listOf("Chablis", "Meursault"))

        assertEquals(2, server.requestCount)
        val vectors =
            List(2) {
                Json.parseToJsonElement(server.takeRequest().body.readUtf8())
                    .jsonObject
                    .getValue("vector")
                    .jsonArray
                    .map { element -> element.jsonPrimitive.content.toFloat() }
            }
        // The searches run at the same time, so either may arrive first.
        assertEquals(setOf(chablisVector, meursaultVector), vectors.toSet())
    }

    @Test
    fun `answers each question with its own context, in the order asked`() = runTest {
        server.dispatcher = SearchDispatcher { vector ->
            when (vector) {
                chablisVector -> matches(match("1", 0.75, "Chablis note", "My Notes"))
                else -> matches(match("2", 0.5, "Meursault fact", "Guide"))
            }
        }

        val contexts = knowledge.contextFor(listOf("Chablis", "Meursault"))

        assertEquals(2, contexts.size)
        assertEquals(listOf("Chablis note"), contexts[0].personalNotes.map { it.content })
        assertEquals(emptyList<RagQueryResult>(), contexts[0].otherContext)
        assertEquals(emptyList<RagQueryResult>(), contexts[1].personalNotes)
        assertEquals(listOf("Meursault fact (Source: Guide)"), contexts[1].otherContext.map { it.content })
    }

    @Test
    fun `keeps the order asked even when an earlier question is answered last`() {
        server.dispatcher = SearchDispatcher { vector ->
            when (vector) {
                // The first question is the slow one, so the second is answered before it.
                chablisVector -> matches(match("1", 0.75, "Chablis note", "My Notes"), delayMillis = 400)
                else -> matches(match("2", 0.5, "Meursault note", "My Notes"))
            }
        }

        val contexts = runBlocking { knowledge.contextFor(listOf("Chablis", "Meursault")) }

        assertEquals(listOf("Chablis note"), contexts[0].personalNotes.map { it.content })
        assertEquals(listOf("Meursault note"), contexts[1].personalNotes.map { it.content })
    }

    @Test
    fun `makes no requests and returns nothing for no questions`() = runTest {
        val contexts = knowledge.contextFor(emptyList())

        assertEquals(emptyList<WineContext>(), contexts)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `a failed search fails the whole batch`() {
        server.dispatcher = SearchDispatcher { vector -> if (vector == meursaultVector) failure(500) else matches() }

        val error =
            assertThrows(HttpException::class.java) {
                runBlocking { knowledge.contextFor(listOf("Chablis", "Meursault")) }
            }

        assertEquals(500, error.code())
    }

    // --- The searches do not wait for one another ---
    // A menu has dozens of wines, and one search takes a fraction of a second, so one after the other it adds up to
    // seconds of waiting. The OkHttp client already limits itself to five requests at a time to one host, so nothing
    // more is needed to be polite to Pinecone.

    @Test
    fun `the searches run at the same time`() {
        val dispatcher = SearchDispatcher { matches(delayMillis = 300) }
        server.dispatcher = dispatcher

        runBlocking { knowledge.contextFor(listOf("Chablis", "Meursault", "Puligny")) }

        assertEquals(3, server.requestCount)
        assertTrue(
            "One search waited for the one before it (most at once: ${dispatcher.mostAtOnce.get()})",
            dispatcher.mostAtOnce.get() >= 2,
        )
    }

    @Test
    fun `many questions take about as long as one`() {
        // Ten searches of a third of a second each: three and a half seconds one after the other.
        server.dispatcher = SearchDispatcher { matches(delayMillis = 300) }
        val questions = List(10) { "Wine $it" }

        val millis = measureTimeMillis { runBlocking { knowledge.contextFor(questions) } }

        assertTrue("Took $millis ms, so the searches were not at the same time", millis < 2000)
    }

    @Test
    fun `a failed search does not wait for the slow ones`() {
        server.dispatcher = SearchDispatcher { vector ->
            // The first question's search takes three seconds; the second fails at once.
            if (vector == chablisVector) matches(delayMillis = 3000) else failure(500)
        }

        val millis = measureTimeMillis {
            assertThrows(HttpException::class.java) {
                runBlocking { knowledge.contextFor(listOf("Chablis", "Meursault")) }
            }
        }

        assertTrue("Waited $millis ms for a search that no longer mattered", millis < 2000)
    }
}
