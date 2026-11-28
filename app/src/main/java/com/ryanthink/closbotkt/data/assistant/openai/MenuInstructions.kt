package com.ryanthink.closbotkt.data.assistant.openai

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
internal fun menuSummaryInstructions(burgundyFocus: Boolean, contexts: List<WineContext>): String =
    TODO("Port createMenuSummarySystemPrompt")

internal const val MAX_CONTEXT_ITEMS = 10
