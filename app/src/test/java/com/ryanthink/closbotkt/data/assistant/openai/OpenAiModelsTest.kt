package com.ryanthink.closbotkt.data.assistant.openai

import com.jakewharton.retrofit2.converter.kotlinx.serialization.asConverterFactory
import com.ryanthink.closbotkt.data.knowledge.RecordingKnowledgeBase
import com.ryanthink.closbotkt.data.settings.FakeSettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit

/**
 * Which model, and how much reasoning, each kind of request to OpenAI asks for, against a fake server. The repository
 * makes five kinds: a chat reply, reading a menu photo, recommending from the menu, reading a bottle's label, and
 * describing the bottle. Each has its own [ModelChoice], so these tests give them all different ones and check that
 * every request carries its own.
 */
class OpenAiModelsTest {

    private val server = MockWebServer()
    private val settings = FakeSettingsRepository(burgundyFocus = false)

    private val chat = ModelChoice("chat-model", ReasoningEffort.NONE)
    private val menuReading = ModelChoice("menu-reading-model", ReasoningEffort.MEDIUM)
    private val menuSummary = ModelChoice("menu-summary-model", ReasoningEffort.LOW)
    private val labelReading = ModelChoice("label-reading-model", ReasoningEffort.HIGH)
    private val bottleDescription = ModelChoice("bottle-description-model", ReasoningEffort.XHIGH)
    private val distinctModels = OpenAiModels(chat, menuReading, menuSummary, labelReading, bottleDescription)

    private val photo = byteArrayOf(1, 2, 3)

    @Before
    fun setUp() {
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun repository(models: OpenAiModels): OpenAiWineAssistantRepository {
        val client = OkHttpClient.Builder().addInterceptor(OpenAiAuthInterceptor(apiKey = "test-key")).build()
        val retrofit =
            Retrofit.Builder()
                .baseUrl(server.url("/"))
                .client(client)
                .addConverterFactory(
                    Json { ignoreUnknownKeys = true }.asConverterFactory("application/json".toMediaType())
                )
                .build()
        return OpenAiWineAssistantRepository(
            retrofit.create(OpenAiApi::class.java),
            RecordingKnowledgeBase(),
            settings,
            models,
        )
    }

    private fun enqueueReplies(vararg texts: String) {
        texts.forEachIndexed { index, text ->
            val quoted = Json.encodeToString(text)
            server.enqueue(
                MockResponse()
                    .setBody(
                        """{"id":"resp_$index","output":[""" +
                            """{"type":"reasoning","summary":[]},""" +
                            """{"type":"message","content":[{"type":"output_text","text":$quoted}]}]}"""
                    )
            )
        }
    }

    /** The JSON body of the next request the server received. */
    private fun nextRequest(): JsonObject = Json.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject

    private fun JsonObject.assertAsks(choice: ModelChoice) {
        assertEquals(choice.model, getValue("model").jsonPrimitive.content)
        assertEquals(
            choice.reasoningEffort.name.lowercase(),
            getValue("reasoning").jsonObject.getValue("effort").jsonPrimitive.content,
        )
    }

    @Test
    fun `a chat reply asks for the chat model`() = runTest {
        enqueueReplies("Hello!")

        repository(distinctModels).invokeChat("Hi").first()

        nextRequest().assertAsks(chat)
    }

    @Test
    fun `reading a menu and recommending from it ask for their own models`() = runTest {
        enqueueReplies("Chablis", "Try the Chablis.")

        repository(distinctModels).recommendFromMenu(photo)

        nextRequest().assertAsks(menuReading)
        nextRequest().assertAsks(menuSummary)
    }

    @Test
    fun `reading a label and describing the bottle ask for their own models`() = runTest {
        enqueueReplies("Producer: Domaine Leflaive", "A lovely white.")

        repository(distinctModels).describeWineBottle(photo)

        nextRequest().assertAsks(labelReading)
        nextRequest().assertAsks(bottleDescription)
    }

    @Test
    fun `an answer after a reasoning step is still read`() = runTest {
        // The replies above begin with a "reasoning" item, as a reasoning model's do; the text is in the "message".
        enqueueReplies("Hello there!")

        val reply = repository(distinctModels).invokeChat("Hi").first()

        assertEquals("Hello there!", reply)
    }

    @Test
    fun `by default extracting text from a photo uses no reasoning and the rest low`() = runTest {
        enqueueReplies("Hello!", "Chablis", "Try the Chablis.", "Producer: Domaine Leflaive", "A lovely white.")
        val repository = repository(OpenAiModels())

        repository.invokeChat("Hi").first()
        repository.recommendFromMenu(photo)
        repository.describeWineBottle(photo)

        val luna = "gpt-6-luna"
        nextRequest().assertAsks(ModelChoice(luna, ReasoningEffort.LOW)) // chat
        nextRequest().assertAsks(ModelChoice(luna, ReasoningEffort.NONE)) // reading the menu
        nextRequest().assertAsks(ModelChoice(luna, ReasoningEffort.LOW)) // recommending from it
        nextRequest().assertAsks(ModelChoice(luna, ReasoningEffort.NONE)) // reading the label
        nextRequest().assertAsks(ModelChoice(luna, ReasoningEffort.LOW)) // describing the bottle
    }

    @Test
    fun `the defaults do not use a model that is being shut down`() {
        val defaults = OpenAiModels()

        listOf(
                defaults.chat,
                defaults.menuReading,
                defaults.menuSummary,
                defaults.labelReading,
                defaults.bottleDescription,
            )
            .forEach { choice ->
                assertFalse(choice.model, choice.model.startsWith("gpt-4"))
                assertFalse(choice.model, choice.model.startsWith("gpt-5"))
            }
    }
}
