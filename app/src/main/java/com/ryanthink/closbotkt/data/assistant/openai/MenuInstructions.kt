package com.ryanthink.closbotkt.data.assistant.openai

import com.ryanthink.closbotkt.data.knowledge.RagQueryResult
import com.ryanthink.closbotkt.data.knowledge.WineContext

/**
 * The prompt that goes with the menu photo: asks the vision model to list the wines, one per line, as plain text.
 *
 * Ported from `parseWineMenuPrompt` in the old app's `prompt.service.ts` (English only).
 */
internal fun menuReadingPrompt(): String =
    "You are a sommelier reading a wine list. Please review the menu in the photo and provide a summary of the wines listed. Each wine should be on a new line. Include the name, region, and any other relevant information. Please do not include any other text or formatting. Please respond in English."

/**
 * Builds the system instructions for summarizing a wine list and recommending a wine.
 *
 * Ported from `createMenuSummarySystemPrompt` in the old app's `prompt.service.ts` (English only). It is the menu
 * counterpart of [sommelierInstructions], with these differences:
 * - [contexts] holds one [WineContext] per wine on the list, and they are merged: all the personal notes in order, and
 *   the other context sorted by score (best first) with repeats removed.
 * - At most [MAX_CONTEXT_ITEMS] notes in all. Personal notes always stay; other context is cut from the lowest score to
 *   make room.
 * - The base prompt says a wine list is provided, asks for a short summary (four or five highlights if the list is
 *   long), and a dinner recommendation that MUST be on the list (notes about wines that are not on the list must not be
 *   recommended).
 */
internal fun menuSummaryInstructions(burgundyFocus: Boolean, contexts: List<WineContext>): String {
    val fromBurgundyModifier = if (burgundyFocus) "from Burgundy" else ""
    val allPersonalNotes = contexts.flatMap { it.personalNotes }

    val stringBuilder = StringBuilder()
    stringBuilder.append(
        "You are a sommelier with expertise in wine $fromBurgundyModifier. You are acting as my personal assistant. You will be provided a wine list. Please provide a summary of the wines. If there are a lot on the menu, mention only four or five highlights. Do your best to make a recommendation for drinking with dinner, but IT MUST be something from the wine list. DO NOT include something from my notes that is not on the wine list. Please return text with only markdown formatting. Please respond in English. "
    )

    if (!allPersonalNotes.isEmpty()) {
        val personalNotes = combineQueryResults(allPersonalNotes)
        stringBuilder.append(
            "Here are some of my personal notes. Make sure to use consider them when making a recommendation.$NEW_LINE $personalNotes"
        )
    }

    val allOtherContext: List<String> =
        HashSet<String>(contexts.flatMap { it.otherContext }.sortedBy { it.score }.map { it.content }).toList()

    if (!allOtherContext.isEmpty()) {
        val totalContextItems = allPersonalNotes.size + allOtherContext.size
        var contextToUse = allOtherContext
        if (totalContextItems > MAX_CONTEXT_ITEMS) {
            val otherContextItemsToTake = MAX_CONTEXT_ITEMS - allPersonalNotes.size
            contextToUse = allOtherContext.subList(0, otherContextItemsToTake - 1)
        }

        // TODO use limit
        val contextToUsePrompt = contextToUse.joinToString(NEW_LINE)
        stringBuilder.append(
            "$NEW_LINE You have access to some of my additional notes: $contextToUsePrompt. Be sure to include it if relevant. Also be sure to mention the source."
        )
    }

    return stringBuilder.toString()
}

private fun combineQueryResults(notes: List<RagQueryResult>?): String {
    if (notes.orEmpty().isEmpty()) {
        return ""
    }

    return notes.orEmpty().map { it.content }.joinToString(".")
}

internal const val MAX_CONTEXT_ITEMS = 10

internal const val NEW_LINE = "\n\n"
