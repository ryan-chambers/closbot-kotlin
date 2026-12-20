package com.ryanthink.closbotkt.data

import com.ryanthink.closbotkt.data.assistant.openai.ModelChoice
import com.ryanthink.closbotkt.data.assistant.openai.OpenAiModels
import com.ryanthink.closbotkt.data.assistant.openai.ReasoningEffort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** How the live tests choose their models from environment variables (see [liveModels]). */
class LiveModelsTest {

    @Test
    fun `with nothing set the app's defaults are used`() {
        assertEquals(OpenAiModels(), liveModels(emptyMap()))
    }

    @Test
    fun `a model applies to every kind of request and keeps each one's default effort`() {
        val models = liveModels(mapOf("OPENAI_MODEL" to "gpt-6.1-terra"))

        assertEquals(
            OpenAiModels(
                chat = ModelChoice("gpt-6.1-terra", ReasoningEffort.LOW),
                menuReading = ModelChoice("gpt-6.1-terra", ReasoningEffort.NONE),
                menuSummary = ModelChoice("gpt-6.1-terra", ReasoningEffort.LOW),
                labelReading = ModelChoice("gpt-6.1-terra", ReasoningEffort.NONE),
                bottleDescription = ModelChoice("gpt-6.1-terra", ReasoningEffort.LOW),
            ),
            models,
        )
    }

    @Test
    fun `an effort applies to every kind of request and keeps the default model`() {
        val models = liveModels(mapOf("OPENAI_REASONING_EFFORT" to "Medium"))

        val medium = ModelChoice("gpt-6-luna", ReasoningEffort.MEDIUM)
        assertEquals(OpenAiModels(medium, medium, medium, medium, medium), models)
    }

    @Test
    fun `the menu settings change only the reading of the menu`() {
        val models =
            liveModels(
                mapOf(
                    "OPENAI_MENU_MODEL" to "gpt-6.1-terra",
                    "OPENAI_MENU_REASONING_EFFORT" to "high",
                )
            )

        assertEquals(ModelChoice("gpt-6.1-terra", ReasoningEffort.HIGH), models.menuReading)
        assertEquals(OpenAiModels().copy(menuReading = models.menuReading), models)
    }

    @Test
    fun `the menu settings win over the general ones`() {
        val models =
            liveModels(
                mapOf(
                    "OPENAI_MODEL" to "model-a",
                    "OPENAI_REASONING_EFFORT" to "none",
                    "OPENAI_MENU_MODEL" to "model-b",
                )
            )

        assertEquals(ModelChoice("model-b", ReasoningEffort.NONE), models.menuReading)
        assertEquals(ModelChoice("model-a", ReasoningEffort.NONE), models.chat)
    }

    @Test
    fun `blank values are the same as not set`() {
        assertEquals(OpenAiModels(), liveModels(mapOf("OPENAI_MODEL" to " ", "OPENAI_MENU_REASONING_EFFORT" to "")))
    }

    @Test
    fun `an effort that does not exist says which ones do`() {
        val error =
            assertThrows(IllegalArgumentException::class.java) {
                liveModels(mapOf("OPENAI_REASONING_EFFORT" to "extreme"))
            }

        assertTrue(error.message, error.message!!.contains("extreme") && error.message!!.contains("medium"))
    }

    @Test
    fun `a model and an effort are read from model colon effort`() {
        assertEquals(ModelChoice("gpt-6.1-terra", ReasoningEffort.MEDIUM), parseModelChoice("gpt-6.1-terra:medium"))
        assertEquals(ModelChoice("gpt-6-luna", ReasoningEffort.LOW), parseModelChoice(" gpt-6-luna : LOW "))
    }

    @Test
    fun `a model alone gets the default effort`() {
        assertEquals(ModelChoice("gpt-6.1-terra", ReasoningEffort.LOW), parseModelChoice("gpt-6.1-terra"))
    }

    @Test
    fun `an empty model is refused`() {
        assertThrows(IllegalArgumentException::class.java) { parseModelChoice(":low") }
    }
}
