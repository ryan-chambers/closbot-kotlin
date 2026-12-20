package com.ryanthink.closbotkt.data

import com.ryanthink.closbotkt.data.assistant.openai.ModelChoice
import com.ryanthink.closbotkt.data.assistant.openai.OpenAiModels
import com.ryanthink.closbotkt.data.assistant.openai.ReasoningEffort

/**
 * The models the live tests use: the app's defaults, unless environment variables say otherwise. These are not secrets,
 * so they can go on the command line: `OPENAI_MODEL=gpt-6.1-terra ./gradlew …`.
 * - `OPENAI_MODEL`: the model for every kind of request.
 * - `OPENAI_REASONING_EFFORT`: `none`, `low`, `medium`, `high`, `xhigh` or `max`, for every kind of request.
 * - `OPENAI_MENU_MODEL` and `OPENAI_MENU_REASONING_EFFORT`: the same, for reading the menu photo only (the hardest job,
 *   so the one most likely to need a bigger model). They win over the two above.
 *
 * Anything left out keeps the app's default for that kind of request. A value that is not an effort fails with a
 * message that lists them.
 */
fun liveModels(environment: Map<String, String> = System.getenv()): OpenAiModels {
    fun ModelChoice.with(modelName: String?, effortName: String?) =
        ModelChoice(
            model = modelName?.takeIf { it.isNotBlank() } ?: model,
            reasoningEffort = effortName?.takeIf { it.isNotBlank() }?.let(::parseEffort) ?: reasoningEffort,
        )

    val defaults = OpenAiModels()
    fun ModelChoice.everywhere() = with(environment["OPENAI_MODEL"], environment["OPENAI_REASONING_EFFORT"])

    return OpenAiModels(
        chat = defaults.chat.everywhere(),
        menuReading =
            defaults.menuReading
                .everywhere()
                .with(environment["OPENAI_MENU_MODEL"], environment["OPENAI_MENU_REASONING_EFFORT"]),
        menuSummary = defaults.menuSummary.everywhere(),
        labelReading = defaults.labelReading.everywhere(),
        bottleDescription = defaults.bottleDescription.everywhere(),
    )
}

/** Reads "model:effort", for example `gpt-6-luna:low`. The effort may be left out, which means the default. */
fun parseModelChoice(text: String): ModelChoice {
    val model = text.substringBefore(":").trim()
    val effort = text.substringAfter(":", missingDelimiterValue = "").trim()
    require(model.isNotEmpty()) { "No model in \"$text\"" }
    return ModelChoice(model, if (effort.isEmpty()) OpenAiModels.ANSWERING.reasoningEffort else parseEffort(effort))
}

private fun parseEffort(name: String): ReasoningEffort =
    ReasoningEffort.entries.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }
        ?: throw IllegalArgumentException(
            "\"$name\" is not a reasoning effort; use one of ${ReasoningEffort.entries.joinToString { it.name.lowercase() }}"
        )
