package com.ryanthink.closbotkt.data.assistant.openai

import app.cash.turbine.test
import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import com.ryanthink.closbotkt.data.assistant.NoWinesOnMenuException
import com.ryanthink.closbotkt.data.knowledge.RagQueryResult
import com.ryanthink.closbotkt.data.knowledge.RecordingKnowledgeBase
import com.ryanthink.closbotkt.data.knowledge.WineContext
import com.ryanthink.closbotkt.data.settings.FakeSettingsRepository
import java.io.IOException
import java.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit

/**
 * The menu recommendation of [OpenAiWineAssistantRepository], against a fake server. A menu makes two requests to
 * OpenAI: the first sends the photo and gets the wine names back; the second sends the names (with any notes in the
 * instructions) and gets the recommendation.
 */
class OpenAiWineAssistantRepositoryMenuTest {

    private val server = MockWebServer()
    private val knowledge = RecordingKnowledgeBase()
    private val settings = FakeSettingsRepository(burgundyFocus = true)
    private lateinit var repository: OpenAiWineAssistantRepository

    private val photo = byteArrayOf(1, 2, 3, 4, 5)
    private val menuText = "2019 Domaine Leflaive Puligny-Montrachet\n2020 Chateau Haut-Bailly"

    @Before
    fun setUp() {
        server.start()
        val json = Json { ignoreUnknownKeys = true }
        val client = OkHttpClient.Builder().addInterceptor(OpenAiAuthInterceptor(apiKey = "test-key")).build()
        val retrofit =
            Retrofit.Builder()
                .baseUrl(server.url("/"))
                .client(client)
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build()
        repository = OpenAiWineAssistantRepository(retrofit.create(OpenAiApi::class.java), knowledge, settings)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun enqueueReply(id: String, text: String) {
        // encodeToString escapes the quotes and newlines for us, so a multi-line menu is valid JSON.
        val quoted = Json.encodeToString(text)
        server.enqueue(
            MockResponse()
                .setBody(
                    """{"id":"$id","output":[{"type":"message","content":[{"type":"output_text","text":$quoted}]}]}"""
                )
        )
    }

    /** The usual happy path: the first reply lists the wines, the second is the recommendation. */
    private fun enqueueMenuReplies(wines: String = menuText, recommendation: String = "Go for the **Leflaive**.") {
        enqueueReply(id = "resp_read", text = wines)
        enqueueReply(id = "resp_menu", text = recommendation)
    }

    private val leflaiveNotes =
        WineContext(
            personalNotes = listOf(RagQueryResult(score = 92f, content = "I loved the Leflaive")),
            otherContext = listOf(RagQueryResult(score = 88f, content = "Puligny is elegant")),
        )

    // --- Request 1: reading the photo ---

    @Test
    fun `sends the photo to be read as a high detail image next to the reading prompt`() = runTest {
        enqueueMenuReplies()

        repository.recommendFromMenu(photo)

        val body = server.takeRequest().body.readUtf8()
        val expectedImage = "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(photo)
        assertTrue(body.contains("\"type\":\"input_image\""))
        assertTrue(body.contains("\"image_url\":\"$expectedImage\""))
        assertTrue(body.contains("\"detail\":\"high\""))
        assertTrue(body.contains("\"type\":\"input_text\""))
        assertTrue("The reading prompt should go with the photo", body.contains("reading a wine list"))
    }

    @Test
    fun `the photo request does not continue the chat conversation`() = runTest {
        enqueueReply(id = "resp_chat", text = "Hello!")
        repository.invokeChat("Hi").test {
            awaitItem()
            awaitComplete()
        }
        server.takeRequest() // the chat request
        enqueueMenuReplies()

        repository.recommendFromMenu(photo)

        assertFalse(server.takeRequest().body.readUtf8().contains("previous_response_id"))
        assertFalse(server.takeRequest().body.readUtf8().contains("previous_response_id"))
    }

    // --- Looking up notes ---

    @Test
    fun `looks up all the wines on the menu in one batch`() = runTest {
        enqueueMenuReplies()

        repository.recommendFromMenu(photo)

        // One call with every wine, not one call per wine: that is what lets the embeddings be fetched together.
        assertEquals(
            listOf(listOf("2019 Domaine Leflaive Puligny-Montrachet", "2020 Chateau Haut-Bailly")),
            knowledge.batches,
        )
    }

    @Test
    fun `trims the lines and skips the blank ones`() = runTest {
        enqueueMenuReplies(wines = "\n  Chablis 2020  \n\n   \nMeursault 2019\n")

        repository.recommendFromMenu(photo)

        assertEquals(listOf("Chablis 2020", "Meursault 2019"), knowledge.queries)
    }

    @Test
    fun `does not look anything up when the Burgundy focus is off`() = runTest {
        settings.setBurgundyFocus(false)
        knowledge.context = leflaiveNotes
        enqueueMenuReplies()

        repository.recommendFromMenu(photo)

        assertTrue(knowledge.queries.isEmpty())
        server.takeRequest() // the photo request
        val summary = server.takeRequest().body.readUtf8()
        assertFalse(summary.contains("I loved the Leflaive"))
        assertFalse(summary.contains("Burgundy"))
    }

    @Test
    fun `if a lookup fails the recommendation is still made, without notes`() = runTest {
        knowledge.failure = IOException("Pinecone is down")
        enqueueMenuReplies()

        val recommendation = repository.recommendFromMenu(photo)

        assertEquals("Go for the **Leflaive**.", recommendation)
        server.takeRequest()
        assertFalse(server.takeRequest().body.readUtf8().contains("personal notes", ignoreCase = true))
    }

    @Test
    fun `a cancelled lookup cancels the recommendation instead of being swallowed`() = runTest {
        knowledge.failure = CancellationException("cancelled")
        enqueueMenuReplies()

        try {
            repository.recommendFromMenu(photo)
            fail("Expected the CancellationException to propagate")
        } catch (expected: CancellationException) {
            // Carrying on would make the summary request after the caller gave up.
        }

        assertEquals("Only the photo request was made", 1, server.requestCount)
    }

    // --- Request 2: the recommendation ---

    @Test
    fun `sends the wines as the input and the notes in the instructions`() = runTest {
        knowledge.context = leflaiveNotes
        enqueueMenuReplies()

        repository.recommendFromMenu(photo)

        server.takeRequest() // the photo request
        val body = server.takeRequest().body.readUtf8()
        val instructions = body.substringAfter("\"instructions\":").substringBefore("\"input\":")
        assertTrue(instructions.contains("wine list"))
        assertTrue(instructions.contains("I loved the Leflaive"))
        assertTrue(instructions.contains("Puligny is elegant"))
        assertTrue(
            "The input is the wines, one per line",
            body.contains("\"input\":\"2019 Domaine Leflaive Puligny-Montrachet\\n2020 Chateau Haut-Bailly\""),
        )
    }

    @Test
    fun `returns the recommendation text`() = runTest {
        enqueueMenuReplies(recommendation = "Go for the **Leflaive**.")

        assertEquals("Go for the **Leflaive**.", repository.recommendFromMenu(photo))
    }

    @Test
    fun `a following chat message continues from the recommendation`() = runTest {
        enqueueMenuReplies()
        repository.recommendFromMenu(photo)
        server.takeRequest()
        server.takeRequest()
        enqueueReply(id = "resp_chat", text = "It pairs well with fish.")

        repository.invokeChat("What would it pair with?").test {
            awaitItem()
            awaitComplete()
        }

        assertTrue(server.takeRequest().body.readUtf8().contains("\"previous_response_id\":\"resp_menu\""))
    }

    // --- Failures ---

    @Test
    fun `a photo with no wines fails with NoWinesOnMenuException and goes no further`() = runTest {
        knowledge.context = leflaiveNotes
        enqueueReply(id = "resp_read", text = "  \n \n")

        try {
            repository.recommendFromMenu(photo)
            fail("Expected NoWinesOnMenuException")
        } catch (expected: NoWinesOnMenuException) {
            // expected
        }

        assertTrue(knowledge.queries.isEmpty())
        assertEquals("No recommendation request was made", 1, server.requestCount)
    }

    @Test
    fun `a failed photo request fails the recommendation`() = runTest {
        server.enqueue(MockResponse().setResponseCode(500))

        try {
            repository.recommendFromMenu(photo)
            fail("Expected the server error to propagate")
        } catch (expected: Exception) {
            assertFalse(expected is NoWinesOnMenuException)
        }
    }

    @Test
    fun `a failed recommendation request fails the recommendation`() = runTest {
        enqueueReply(id = "resp_read", text = menuText)
        server.enqueue(MockResponse().setResponseCode(500))

        try {
            repository.recommendFromMenu(photo)
            fail("Expected the server error to propagate")
        } catch (expected: Exception) {
            assertFalse(expected is NoWinesOnMenuException)
        }
    }
}
