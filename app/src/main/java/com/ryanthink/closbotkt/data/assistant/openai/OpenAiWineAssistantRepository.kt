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
data class WineBottleInfo(val producer: String, val appellation: String?, val vintage: String?)

@Singleton
class OpenAiWineAssistantRepository
@Inject
constructor(
    private val api: OpenAiApi,
    private val knowledge: KnowledgeBase,
    private val settings: SettingsRepository,
    private val models: OpenAiModels = OpenAiModels(),
) : WineAssistantRepository {

    private var previousResponseId: String? = null

    override fun invokeChat(userMessage: String): Flow<String> = flow {
        val trimmedMessage = userMessage.trim()
        val burgundyFocus = settings.burgundyFocus.first()
        val context =
            if (burgundyFocus && trimmedMessage.length > 10) contextsOrEmpty(listOf(trimmedMessage)).firstOrNull()
            else null
        val instructions = sommelierInstructions(burgundyFocus, context)

        emit(
            respond(
                request =
                    ResponsesApiRequest(
                        model = models.chat.model,
                        instructions = instructions,
                        input = trimmedMessage,
                        previousResponseId = previousResponseId,
                        reasoning = models.chat.reasoning,
                    )
            )
        )
    }

    override suspend fun recommendFromMenu(photo: ByteArray): String {
        val burgundyFocus = settings.burgundyFocus.first()

        val wines = readWines(photo)
        val contexts = if (burgundyFocus) contextsOrEmpty(wines) else emptyList()

        return summarize(wines, burgundyFocus, contexts)
    }

    private suspend fun readWines(photo: ByteArray): List<String> {
        val wineMenuResponse =
            readImage(
                choice = models.menuReading,
                prompt = menuReadingPrompt(),
                photo = photo,
                detail = "high",
            )

        val lines = wineMenuResponse.orEmpty().split("\n").map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) {
            throw NoWinesOnMenuException()
        }
        return lines
    }

    private suspend fun summarize(wines: List<String>, burgundyFocus: Boolean, contexts: List<WineContext>): String {
        return respond(
            ResponsesApiRequest(
                model = models.menuSummary.model,
                instructions = menuSummaryInstructions(burgundyFocus, contexts),
                input = wines.joinToString("\n"),
                reasoning = models.menuSummary.reasoning,
            )
        )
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

        var instructions: String

        if (burgundyFocus) {
            val wineContext: WineContext? = contextsOrEmpty(listOf(wineLabel)).firstOrNull()
            instructions = sommelierInstructions(true, wineContext)
        } else {
            instructions = sommelierInstructions(false, null)
        }

        val input = describeWinePrompt(wineLabel, burgundyFocus)

        return respond(
            request =
                ResponsesApiRequest(
                    model = models.bottleDescription.model,
                    instructions = instructions,
                    input = input,
                    previousResponseId = previousResponseId,
                    reasoning = models.bottleDescription.reasoning,
                )
        )
    }

    override suspend fun readLabels(photo: ByteArray): List<String> {
        // TODO re-factor so that readLabels and describeWineBottle call the same private function but format
        // the response differently
        val wineInfo =
            parseWineLabelResponse(
                readImage(choice = models.labelReading, prompt = readWinePhotoPrompt(), photo = photo, detail = "auto")
            )

        val labels = ArrayList<String>()
        labels.add(wineInfo.producer)
        if (wineInfo.appellation != null) {
            labels.add(wineInfo.appellation)
        }
        if (wineInfo.vintage != null) {
            labels.add(wineInfo.vintage)
        }

        return labels
    }

    private suspend fun readWineLabel(photo: ByteArray): String {
        return parseWineLabelResponseToOneLine(
            readImage(choice = models.labelReading, prompt = readWinePhotoPrompt(), photo = photo, detail = "auto")
        )
    }

    private suspend fun readImage(choice: ModelChoice, prompt: String, photo: ByteArray, detail: String): String? {
        val url = "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(photo)
        val message = InputMessage("user", listOf(InputContent.Text(prompt), InputContent.Image(url, detail)))
        return api.createImageResponse(ResponsesApiImageRequest(choice.model, listOf(message), choice.reasoning))
            .outputText()
    }

    private suspend fun respond(request: ResponsesApiRequest): String {
        val response = api.createResponse(request)
        previousResponseId = response.id
        return response.outputText() ?: error("OpenAI response had no reply text")
    }

    private fun parseWineLabelResponseToOneLine(response: String?): String {
        //        Timber.i(response)
        //
        //        if (response.isNullOrBlank()) throw CouldNotIdentifyBottleException()
        //
        //        val lines = response.split("\n")
        //        var producer: String? = null
        //        var appellation: String? = null
        //        var vintage: String? = null
        //
        //        lines.forEach {
        //            val kv = it.split(":", limit = 2).map { linePart -> linePart.trim() }
        //            if (kv.size == 2) {
        //                val value = kv[1]
        //                val key = kv.first().lowercase(Locale.ENGLISH)
        //                when (key) {
        //                    "producer" -> {
        //                        producer = value
        //                    }
        //
        //                    "appellation" -> {
        //                        appellation = value
        //                    }
        //
        //                    "vintage" -> {
        //                        vintage = value
        //                    }
        //                }
        //            }
        //        }
        //
        //        if (producer.isNullOrBlank() || isNotApplicable(producer)) {
        //            throw CouldNotIdentifyBottleException()
        //        }

        val wineBottleInfo = parseWineLabelResponse(response)
        val sb = StringBuilder(wineBottleInfo.producer)
        if (wineBottleInfo.appellation != null && !isNotApplicable(wineBottleInfo.appellation)) {
            sb.append(" $wineBottleInfo.appellation")
        }
        if (wineBottleInfo.vintage != null && !isNotApplicable(wineBottleInfo.vintage)) {
            sb.append(" $wineBottleInfo.vintage")
        }

        return sb.toString()
    }

    private fun parseWineLabelResponse(response: String?): WineBottleInfo {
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

        return WineBottleInfo(producer = producer, appellation = appellation, vintage = vintage)
    }

    private fun isNotApplicable(s: String): Boolean {
        return s.uppercase(Locale.ENGLISH) == "N/A"
    }
}
