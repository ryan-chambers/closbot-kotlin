package com.ryanthink.closbotkt.data.assistant.openai

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * How hard a reasoning model thinks before it answers. More effort is slower and costs more tokens. These are the
 * values the API accepts in `reasoning.effort`.
 */
@Serializable
enum class ReasoningEffort {
    @SerialName("none") NONE,
    @SerialName("low") LOW,
    @SerialName("medium") MEDIUM,
    @SerialName("high") HIGH,
    @SerialName("xhigh") XHIGH,
    @SerialName("max") MAX,
}

/** The `reasoning` part of a request. */
@Serializable data class Reasoning(val effort: ReasoningEffort)

/** One model and how hard it should think, for one kind of request. */
data class ModelChoice(val model: String, val reasoningEffort: ReasoningEffort) {
    val reasoning: Reasoning
        get() = Reasoning(reasoningEffort)
}

/**
 * Which model, and how much reasoning, [OpenAiWineAssistantRepository] uses for each of its kinds of request. They are
 * separate so that each can be tuned on its own.
 *
 * All five use [LUNA], OpenAI's replacement for `gpt-4o-mini` (which shuts down on 2027-01-14) and `gpt-5.4-nano`
 * (2027-04-01). The two jobs that only extract what is in a photo ([menuReading] and [labelReading]) use no reasoning:
 * in the live comparison (`OpenAiModelComparisonLiveTest`) that read all 37 wines of a test menu, and was faster than
 * any reasoning, with the larger [TERRA] no better. The jobs that write an answer keep [LOW] reasoning.
 */
data class OpenAiModels(
    /** Answering the user's chat messages. */
    val chat: ModelChoice = ANSWERING,
    /** Reading the wines from a photo of a menu. */
    val menuReading: ModelChoice = EXTRACTION,
    /** Recommending from the wines read from a menu. */
    val menuSummary: ModelChoice = ANSWERING,
    /** Reading the producer, appellation and vintage from a photo of a bottle's label. */
    val labelReading: ModelChoice = EXTRACTION,
    /** Describing a bottle once its label has been read. */
    val bottleDescription: ModelChoice = ANSWERING,
) {
    companion object {
        const val LUNA = "gpt-6-luna"
        const val TERRA = "gpt-6.1-terra"

        /** For the jobs that write an answer. */
        val ANSWERING = ModelChoice(LUNA, ReasoningEffort.LOW)

        /** For the jobs that pull text out of a photo, which need no thinking. */
        val EXTRACTION = ModelChoice(LUNA, ReasoningEffort.NONE)
    }
}
