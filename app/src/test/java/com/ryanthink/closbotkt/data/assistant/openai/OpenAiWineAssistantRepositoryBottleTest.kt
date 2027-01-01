package com.ryanthink.closbotkt.data.assistant.openai

import app.cash.turbine.test
import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import com.ryanthink.closbotkt.data.assistant.CouldNotIdentifyBottleException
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
import retrofit2.HttpException
import retrofit2.Retrofit

/**
 * The bottle description of [OpenAiWineAssistantRepository], against a fake server. A bottle makes two requests to
 * OpenAI: the first sends the photo of the label and gets back the producer, appellation and vintage as `Key: value`
 * lines; the second asks for a description of that wine (with any notes in the instructions).
 *
 * The first reply is turned into one line of text, "producer appellation vintage". Most of these tests look at that
 * line, which is what the knowledge base is asked about.
 */
class OpenAiWineAssistantRepositoryBottleTest {

    private val server = MockWebServer()
    private val knowledge = RecordingKnowledgeBase()
    private val settings = FakeSettingsRepository(burgundyFocus = true)
    private lateinit var repository: OpenAiWineAssistantRepository

    private val photo = byteArrayOf(1, 2, 3, 4, 5)
    private val labelReply =
        "Vintage: 2019\nProducer: Domaine Leflaive\nAppellation: Puligny-Montrachet\nGrape Variety: Chardonnay"
    private val label = "Domaine Leflaive Puligny-Montrachet 2019"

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
        // encodeToString escapes the quotes and newlines for us, so a multi-line reply is valid JSON.
        val quoted = Json.encodeToString(text)
        server.enqueue(
            MockResponse()
                .setBody(
                    """{"id":"$id","output":[{"type":"message","content":[{"type":"output_text","text":$quoted}]}]}"""
                )
        )
    }

    /** The usual happy path: the first reply reads the label, the second is the description. */
    private fun enqueueBottleReplies(label: String = labelReply, description: String = "A **lovely** white.") {
        enqueueReply(id = "resp_label", text = label)
        enqueueReply(id = "resp_description", text = description)
    }

    /** What the bottle's label read as, once the model's reply has been turned into one line. */
    private suspend fun labelFrom(modelReply: String): String {
        enqueueBottleReplies(label = modelReply)
        repository.describeWineBottle(photo)
        return knowledge.queries.single()
    }

    private val leflaiveNotes =
        WineContext(
            personalNotes = listOf(RagQueryResult(score = 92f, content = "I loved the Leflaive")),
            otherContext = listOf(RagQueryResult(score = 88f, content = "Puligny is elegant")),
        )

    // --- Request 1: reading the label ---

    @Test
    fun `sends the photo of the label as an image next to the reading prompt`() = runTest {
        enqueueBottleReplies()

        repository.describeWineBottle(photo)

        val body = server.takeRequest().body.readUtf8()
        val expectedImage = "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(photo)
        assertTrue(body.contains("\"type\":\"input_image\""))
        assertTrue(body.contains("\"image_url\":\"$expectedImage\""))
        assertTrue(body.contains("\"type\":\"input_text\""))
        assertTrue("The reading prompt should go with the photo", body.contains("picture of a bottle of wine"))
    }

    @Test
    fun `the photo request does not continue the chat conversation`() = runTest {
        enqueueReply(id = "resp_chat", text = "Hello!")
        repository.invokeChat("Hi").test {
            awaitItem()
            awaitComplete()
        }
        server.takeRequest() // the chat request
        enqueueBottleReplies()

        repository.describeWineBottle(photo)

        assertFalse(server.takeRequest().body.readUtf8().contains("previous_response_id"))
    }

    // --- Reading labels for a note ---

    @Test
    fun `reads the producer, appellation and vintage as separate labels`() = runTest {
        enqueueReply(id = "resp_label", text = "Vintage: 2019\nAppellation: Chablis\nProducer: Dauvissat")

        assertEquals(listOf("Dauvissat", "Chablis", "2019"), repository.readLabels(photo))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `leaves out what the label does not show`() = runTest {
        enqueueReply(id = "resp_label", text = "Vintage: n/a\nProducer: Dauvissat\nAppellation: ")

        assertEquals(listOf("Dauvissat"), repository.readLabels(photo))
    }

    @Test(expected = CouldNotIdentifyBottleException::class)
    fun `cannot read labels without a producer`() = runTest {
        enqueueReply(id = "resp_label", text = "Vintage: 2019\nProducer: N/A")

        repository.readLabels(photo)
    }

    // --- Turning the reply into a label ---

    @Test
    fun `joins the producer, appellation and vintage into one line`() = runTest {
        assertEquals(label, labelFrom(labelReply))
    }

    @Test
    fun `finds the lines in any order, whatever their case and spacing`() = runTest {
        assertEquals(
            label,
            labelFrom("  APPELLATION :  Puligny-Montrachet \nvintage: 2019\n\nproducer:Domaine Leflaive\n"),
        )
    }

    @Test
    fun `the producer alone is enough`() = runTest {
        assertEquals("Domaine Leflaive", labelFrom("Producer: Domaine Leflaive"))
    }

    @Test
    fun `leaves out a vintage or appellation that is not known`() = runTest {
        assertEquals(
            "Domaine Leflaive",
            labelFrom("Vintage: N/A\nProducer: Domaine Leflaive\nAppellation: n/a\nGrape Variety: N/A"),
        )
    }

    @Test
    fun `keeps a colon inside a value`() = runTest {
        assertEquals("Domaine X: Cuvee Y 2019", labelFrom("Vintage: 2019\nProducer: Domaine X: Cuvee Y"))
    }

    // --- Labels that cannot be read ---

    private fun assertCannotIdentify(modelReply: String) = runTest {
        knowledge.context = leflaiveNotes
        enqueueReply(id = "resp_label", text = modelReply)

        try {
            repository.describeWineBottle(photo)
            fail("Expected CouldNotIdentifyBottleException")
        } catch (expected: CouldNotIdentifyBottleException) {
            // expected
        }

        assertTrue("Nothing should be looked up", knowledge.queries.isEmpty())
        assertEquals("No description request should be made", 1, server.requestCount)
    }

    @Test fun `a blank reply cannot identify the bottle`() = assertCannotIdentify("  \n ")

    @Test
    fun `a reply with no producer cannot identify the bottle`() =
        assertCannotIdentify("Vintage: 2019\nAppellation: Puligny-Montrachet")

    @Test
    fun `a producer that is not known cannot identify the bottle`() =
        assertCannotIdentify("Vintage: 2019\nProducer: N/A\nAppellation: Puligny-Montrachet")

    @Test fun `an empty producer cannot identify the bottle`() = assertCannotIdentify("Vintage: 2019\nProducer: \n")

    @Test
    fun `a reply that is not in the format cannot identify the bottle`() =
        assertCannotIdentify("Sorry, I cannot tell what that is.")

    // --- Looking up notes ---

    @Test
    fun `looks the label up once`() = runTest {
        enqueueBottleReplies()

        repository.describeWineBottle(photo)

        assertEquals(listOf(listOf(label)), knowledge.batches)
    }

    @Test
    fun `does not look anything up when the Burgundy focus is off`() = runTest {
        settings.setBurgundyFocus(false)
        knowledge.context = leflaiveNotes
        enqueueBottleReplies()

        repository.describeWineBottle(photo)

        assertTrue(knowledge.queries.isEmpty())
        server.takeRequest() // the label request
        val description = server.takeRequest().body.readUtf8()
        assertFalse(description.contains("I loved the Leflaive"))
        assertFalse(description.contains("Burgundy"))
    }

    @Test
    fun `if the lookup fails the description is still made, without notes`() = runTest {
        knowledge.failure = IOException("Pinecone is down")
        enqueueBottleReplies()

        val description = repository.describeWineBottle(photo)

        assertEquals("A **lovely** white.", description)
        server.takeRequest()
        assertFalse(server.takeRequest().body.readUtf8().contains("personal notes", ignoreCase = true))
    }

    @Test
    fun `a cancelled lookup cancels the description instead of being swallowed`() = runTest {
        knowledge.failure = CancellationException("cancelled")
        enqueueBottleReplies()

        try {
            repository.describeWineBottle(photo)
            fail("Expected the CancellationException to propagate")
        } catch (expected: CancellationException) {
            // Carrying on would make the description request after the caller gave up.
        }

        assertEquals("Only the label request was made", 1, server.requestCount)
    }

    // --- Request 2: the description ---

    @Test
    fun `asks for a description of the wine that was read`() = runTest {
        enqueueBottleReplies()

        repository.describeWineBottle(photo)

        server.takeRequest() // the label request
        val body = server.takeRequest().body.readUtf8()
        val input = body.substringAfter("\"input\":")
        assertTrue("The wine should be in the request", input.contains(label))
        assertTrue("The wine is from Burgundy", input.contains("Burgundy"))
    }

    @Test
    fun `puts the notes in the instructions`() = runTest {
        knowledge.context = leflaiveNotes
        enqueueBottleReplies()

        repository.describeWineBottle(photo)

        server.takeRequest() // the label request
        val body = server.takeRequest().body.readUtf8()
        val instructions = body.substringAfter("\"instructions\":").substringBefore("\"input\":")
        assertTrue(instructions.contains("I loved the Leflaive"))
        assertTrue(instructions.contains("Puligny is elegant"))
    }

    @Test
    fun `returns the description text`() = runTest {
        enqueueBottleReplies(description = "A **lovely** white.")

        assertEquals("A **lovely** white.", repository.describeWineBottle(photo))
    }

    @Test
    fun `a following chat message continues from the description`() = runTest {
        enqueueBottleReplies()
        repository.describeWineBottle(photo)
        server.takeRequest()
        server.takeRequest()
        enqueueReply(id = "resp_chat", text = "It pairs well with fish.")

        repository.invokeChat("What would it pair with?").test {
            awaitItem()
            awaitComplete()
        }

        assertTrue(server.takeRequest().body.readUtf8().contains("\"previous_response_id\":\"resp_description\""))
    }

    // --- Failures ---

    @Test
    fun `a failed label request fails the description`() = runTest {
        server.enqueue(MockResponse().setResponseCode(500))

        try {
            repository.describeWineBottle(photo)
            fail("Expected the server error to propagate")
        } catch (expected: HttpException) {
            assertEquals(500, expected.code())
        }
    }

    @Test
    fun `a failed description request fails the description`() = runTest {
        enqueueReply(id = "resp_label", text = labelReply)
        server.enqueue(MockResponse().setResponseCode(500))

        try {
            repository.describeWineBottle(photo)
            fail("Expected the server error to propagate")
        } catch (expected: HttpException) {
            assertEquals(500, expected.code())
        }
    }
}
