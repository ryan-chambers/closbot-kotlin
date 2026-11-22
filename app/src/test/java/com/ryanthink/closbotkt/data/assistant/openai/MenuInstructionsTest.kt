package com.ryanthink.closbotkt.data.assistant.openai

import com.ryanthink.closbotkt.data.knowledge.RagQueryResult
import com.ryanthink.closbotkt.data.knowledge.WineContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MenuInstructionsTest {

    private fun note(text: String, score: Float = 90f) = RagQueryResult(score = score, content = text)

    private fun context(personal: List<String> = emptyList(), other: List<RagQueryResult> = emptyList()) =
        WineContext(personalNotes = personal.map { note(it) }, otherContext = other)

    private fun instructions(burgundyFocus: Boolean = true, vararg contexts: WineContext) =
        menuSummaryInstructions(burgundyFocus, contexts.toList())

    // --- Reading the photo ---

    @Test
    fun `the reading prompt asks for each wine on its own line`() {
        val prompt = menuReadingPrompt()

        assertTrue(prompt.contains("wine", ignoreCase = true))
        assertTrue(prompt.contains("new line", ignoreCase = true))
    }

    // --- The base prompt ---

    @Test
    fun `describes a sommelier given a wine list and asks for a recommendation from it`() {
        val text = instructions()

        assertTrue(text.contains("sommelier", ignoreCase = true))
        assertTrue(text.contains("wine list", ignoreCase = true))
        assertTrue(text.contains("recommendation", ignoreCase = true))
        assertTrue("The recommendation must come from the list", text.contains("MUST be something from the wine list"))
    }

    @Test
    fun `tells the model not to recommend notes that are not on the list`() {
        assertTrue(instructions().contains("DO NOT include something from my notes that is not on the wine list"))
    }

    @Test
    fun `asks for markdown formatting`() {
        assertTrue(instructions().contains("markdown", ignoreCase = true))
    }

    @Test
    fun `mentions Burgundy when the focus is on and leaves it out when off`() {
        assertTrue(instructions(burgundyFocus = true).contains("Burgundy"))
        assertFalse(instructions(burgundyFocus = false).contains("Burgundy"))
    }

    @Test
    fun `no contexts, and contexts that are all empty, give the same instructions`() {
        assertEquals(instructions(), instructions(contexts = arrayOf(context(), context())))
    }

    @Test
    fun `without context there is no mention of notes and no blank lines`() {
        val text = instructions()

        assertFalse(text.contains("personal notes", ignoreCase = true))
        assertFalse(text.contains("additional notes", ignoreCase = true))
        assertFalse(text.contains("\n\n"))
    }

    // --- Personal notes ---

    @Test
    fun `gathers the personal notes of every wine, in order, and introduces them`() {
        val text =
            instructions(contexts = arrayOf(context(personal = listOf("a", "b")), context(personal = listOf("c"))))

        assertTrue(text.contains("personal notes", ignoreCase = true))
        assertTrue(text.indexOf("a.b.c") > 0)
    }

    // --- Other context ---

    @Test
    fun `gathers other context from every wine and introduces it as additional notes`() {
        val text =
            instructions(
                contexts =
                    arrayOf(
                        context(other = listOf(note("Chablis is steely"))),
                        context(other = listOf(note("Meursault is nutty"))),
                    )
            )

        assertTrue(text.contains("additional notes", ignoreCase = true))
        assertTrue(text.contains("Chablis is steely"))
        assertTrue(text.contains("Meursault is nutty"))
        assertFalse(text.contains("personal notes", ignoreCase = true))
    }

    @Test
    fun `puts the best scoring other context first, across all the wines`() {
        val text =
            instructions(
                contexts =
                    arrayOf(
                        context(other = listOf(note("low", 50f), note("high", 95f))),
                        context(other = listOf(note("middle", 70f))),
                    )
            )

        assertTrue(text.contains("high.middle.low"))
    }

    @Test
    fun `leaves out other context that repeats`() {
        val text =
            instructions(
                contexts =
                    arrayOf(
                        context(other = listOf(note("Chablis is steely", 90f))),
                        context(other = listOf(note("Chablis is steely", 80f))),
                    )
            )

        assertEquals(1, Regex("Chablis is steely").findAll(text).count())
    }

    // --- Both, and the limit ---

    @Test
    fun `puts the personal notes before the other context, each in its own paragraph`() {
        val text = instructions(contexts = arrayOf(context(personal = listOf("mine"), other = listOf(note("theirs")))))

        val paragraphs = text.split("\n\n")

        assertEquals(3, paragraphs.size)
        assertTrue(paragraphs[1].contains("mine"))
        assertTrue(paragraphs[2].contains("theirs"))
        assertFalse(text.contains("\\n"))
    }

    @Test
    fun `keeps at most ten notes in all, dropping the lowest scoring other context`() {
        val personal = List(3) { "personal $it" }
        val other = List(12) { note("other $it", score = 100f - it) } // other 0 scores best

        val text = instructions(contexts = arrayOf(context(personal, other)))

        assertEquals("All personal notes stay", 3, Regex("personal \\d").findAll(text).count())
        assertEquals("Seven other notes fill the rest", 7, Regex("other \\d+").findAll(text).count())
        assertTrue(text.contains("other 6"))
        assertFalse(text.contains("other 7"))
    }

    @Test
    fun `keeps every personal note even when there are more than ten`() {
        val personal = List(12) { "personal $it" }

        val text = instructions(contexts = arrayOf(context(personal, other = listOf(note("other 0")))))

        assertEquals(12, Regex("personal \\d+").findAll(text).count())
        assertFalse("No room is left for other context", text.contains("other 0"))
        assertFalse(text.contains("additional notes", ignoreCase = true))
    }

    @Test
    fun `a limit of ten is the default the tests rely on`() {
        assertEquals(10, MAX_CONTEXT_ITEMS)
    }
}
