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
 * separate so that each can be tuned on its own: reading a menu photo is a harder job than chatting.
 *
 * All five start with the same cheap model. The older `gpt-4o-mini` shuts down on 2027-01-14 and `gpt-5.4-nano` on
 * 2027-04-01, and OpenAI names [LUNA] as the replacement for both. The live comparison test
 * (`OpenAiModelComparisonLiveTest`) is how to judge whether a job needs a bigger one, such as [TERRA].
 */
data class OpenAiModels(
    /** Answering the user's chat messages. */
    val chat: ModelChoice = DEFAULT,
    /** Reading the wines from a photo of a menu. */
    val menuReading: ModelChoice = DEFAULT,
    /** Recommending from the wines read from a menu. */
    val menuSummary: ModelChoice = DEFAULT,
    /** Reading the producer, appellation and vintage from a photo of a bottle's label. */
    val labelReading: ModelChoice = DEFAULT,
    /** Describing a bottle once its label has been read. */
    val bottleDescription: ModelChoice = DEFAULT,
) {
    companion object {
        const val LUNA = "gpt-6-luna"
        const val TERRA = "gpt-6.1-terra"

        val DEFAULT = ModelChoice(LUNA, ReasoningEffort.LOW)
    }
}
