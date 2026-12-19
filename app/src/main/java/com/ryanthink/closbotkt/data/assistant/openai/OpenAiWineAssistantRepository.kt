package com.ryanthink.closbotkt.data.assistant.openai

import com.ryanthink.closbotkt.data.assistant.CouldNotIdentifyBottleException
import com.ryanthink.closbotkt.data.assistant.NoWinesOnMenuException
import com.ryanthink.closbotkt.data.assistant.WineAssistantRepository
import com.ryanthink.closbotkt.data.knowledge.KnowledgeBase
import com.ryanthink.closbotkt.data.knowledge.WineContext
import com.ryanthink.closbotkt.data.settings.SettingsRepository
import java.util.Base64
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import timber.log.Timber

/**
 * Real [WineAssistantRepository] backed by OpenAI's Responses API. Conversation state lives on OpenAI's servers: each
 * reply's id is chained onto the next request via [ResponsesApiRequest.previousResponseId], so this class only ever
 * sends the newest message, not the whole transcript.
 *
 * [Singleton] because [previousResponseId] is this app's one conversation's state; a fresh instance per injection would
 * silently drop it and start a new conversation with OpenAI on every screen recreation.
 */
@Singleton
class OpenAiWineAssistantRepository
@Inject
constructor(
    private val api: OpenAiApi,
    private val knowledge: KnowledgeBase,
    private val settings: SettingsRepository,
) : WineAssistantRepository {

    private var previousResponseId: String? = null

    override fun invokeChat(userMessage: String): Flow<String> = flow {
        val trimmedMessage = userMessage.trim()
        val burgundyFocus = settings.burgundyFocus.first()
        val context =
            if (burgundyFocus && trimmedMessage.length > 10) contextsOrEmpty(listOf(trimmedMessage)).firstOrNull()
            else null
        val instructions = sommelierInstructions(burgundyFocus, context)

        val response =
            api.createResponse(
                ResponsesApiRequest(
                    model = MODEL,
                    instructions = instructions,
                    input = trimmedMessage,
                    previousResponseId = previousResponseId,
                )
            )
        previousResponseId = response.id
        emit(response.outputText() ?: error("OpenAI response had no reply text"))
    }

    override suspend fun recommendFromMenu(photo: ByteArray): String {
        val burgundyFocus = settings.burgundyFocus.first()

        val wines = readWines(photo)
        val contexts = if (burgundyFocus) contextsOrEmpty(wines) else emptyList()

        return summarize(wines, burgundyFocus, contexts)
    }

    private suspend fun readWines(photo: ByteArray): List<String> {
        val base64Photo = Base64.getEncoder().encodeToString(photo)
        val base64Url = "data:image/jpeg;base64,$base64Photo"

        val wineMenuResponse =
            api.createImageResponse(
                ResponsesApiImageRequest(
                    model = MODEL,
                    input =
                        listOf(
                            InputMessage(
                                role = "user",
                                content =
                                    listOf(
                                        InputContent.Text(menuReadingPrompt()),
                                        InputContent.Image(
                                            base64Url,
                                            "high",
                                        ),
                                    ),
                            )
                        ),
                )
            )

        val lines = wineMenuResponse.outputText().orEmpty().split("\n").map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) {
            throw NoWinesOnMenuException()
        }
        return lines
    }

    private suspend fun summarize(wines: List<String>, burgundyFocus: Boolean, contexts: List<WineContext>): String {
        val recommendationResponse =
            api.createResponse(
                ResponsesApiRequest(
                    model = MODEL,
                    instructions = menuSummaryInstructions(burgundyFocus, contexts),
                    input = wines.joinToString("\n"),
                )
            )
        previousResponseId = recommendationResponse.id
        return recommendationResponse.outputText() ?: error("OpenAI response had no reply text")
    }

    /**
     * What the knowledge base knows about [queries], or nothing at all if the lookup fails: a recommendation without
     * notes is better than no recommendation. A cancellation is never swallowed.
     */
    private suspend fun contextsOrEmpty(queries: List<String>): List<WineContext> =
        try {
            knowledge.contextFor(queries)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Exception querying context")
            emptyList()
        }

    override suspend fun describeWineBottle(photo: ByteArray): String {
        val wineLabel = readWineLabel(photo)

        // TODO if burgundy focused, retrieve vintage info (not built in this app yet)
        val burgundyFocus = settings.burgundyFocus.first()

        var instructions = ""

        if (burgundyFocus) {
            val wineContext: WineContext? = contextsOrEmpty(listOf(wineLabel)).firstOrNull()
            instructions = sommelierInstructions(true, wineContext)
        }

        val input = describeWinePrompt(wineLabel, burgundyFocus)
        Timber.d("Querying OpenAI with instructions $instructions, input $input")
        val response =
            api.createResponse(
                ResponsesApiRequest(
                    model = MODEL,
                    instructions = instructions,
                    input = input,
                    previousResponseId = previousResponseId,
                )
            )

        previousResponseId = response.id

        return response.outputText() ?: error("OpenAI response had no reply text")
    }

    private suspend fun readWineLabel(photo: ByteArray): String {
        val base64Photo = Base64.getEncoder().encodeToString(photo)
        val base64Url = "data:image/jpeg;base64,$base64Photo"

        // TODO DRY
        val readBottleResponse =
            api.createImageResponse(
                ResponsesApiImageRequest(
                    model = READ_MENU_MODEL,
                    input =
                        listOf(
                            InputMessage(
                                role = "user",
                                content =
                                    listOf(
                                        InputContent.Text(readWinePhotoPrompt()),
                                        InputContent.Image(
                                            imageUrl = base64Url,
                                            detail = "auto",
                                        ),
                                    ),
                            )
                        ),
                )
            )

        return parseWineLabelResponse(readBottleResponse.outputText())
    }

    private fun parseWineLabelResponse(response: String?): String {
        Timber.i(response)

        if (response.isNullOrBlank()) throw CouldNotIdentifyBottleException()

        val lines = response.split("\n")
        var producer: String? = null
        var appellation: String? = null
        var vintage: String? = null

        lines.forEach {
            val kv = it.split(":", limit = 2).map { linePart -> linePart.trim() }
            if (kv.size == 2) {
                val value = kv[1]
                val key = kv.first().lowercase(Locale.ENGLISH)
                when (key) {
                    "producer" -> {
                        producer = value
                    }

                    "appellation" -> {
                        appellation = value
                    }

                    "vintage" -> {
                        vintage = value
                    }
                }
            }
        }

        if (producer.isNullOrBlank() || isNotApplicable(producer)) {
            throw CouldNotIdentifyBottleException()
        }

        val sb = StringBuilder(producer)
        if (appellation != null && !isNotApplicable(appellation)) {
            sb.append(" $appellation")
        }
        if (vintage != null && !isNotApplicable(vintage)) {
            sb.append(" $vintage")
        }

        return sb.toString()
    }

    private fun isNotApplicable(s: String): Boolean {
        return s.uppercase(Locale.ENGLISH) == "N/A"
    }

    private companion object {
        const val MODEL = "gpt-4o-mini"
        const val READ_MENU_MODEL = "gpt-5.4-nano"
    }
}
