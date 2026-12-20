package com.ryanthink.closbotkt.data.assistant.openai

import com.ryanthink.closbotkt.data.LiveServices
import com.ryanthink.closbotkt.data.knowledge.RecordingKnowledgeBase
import com.ryanthink.closbotkt.data.parseModelChoice
import com.ryanthink.closbotkt.data.settings.FakeSettingsRepository
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test

/**
 * Runs the same photos through several models, and prints what each one made of them and how long it took, so you can
 * choose a model for each kind of request. It is a comparison to read, not a check that passes or fails: the only thing
 * it asserts is that at least one of the models worked.
 *
 * It needs only `OPENAI_API_KEY` (the knowledge base is faked, so Pinecone is not used) and the photos described on
 * [OpenAiWineAssistantRepositoryLiveTest]: `menu.jpg` and `bottle.jpg` in `app/src/test/resources`. Either photo may be
 * missing, and that part is skipped. Every candidate makes a few real, billable calls for each photo.
 *
 * Candidates are written `model:effort`. The default is a small model at two efforts, and the bigger one:
 * `gpt-6-luna:low,gpt-6-luna:medium,gpt-6.1-terra:low`. Change them with `OPENAI_COMPARE`:
 * `OPENAI_COMPARE=gpt-6-luna:none,gpt-6.1-terra:medium ./gradlew testDemoDebugUnitTest --tests '*ComparisonLiveTest'
 * --rerun -i`. The results are printed as a summary at the end of the standard output.
 */
class OpenAiModelComparisonLiveTest {

    private class Result(val candidate: ModelChoice, val photo: String, val millis: Long, val outcome: String)

    @Test
    fun `compares models on the menu and the bottle`() = runBlocking {
        val api = LiveServices.openAiFromEnvironmentOrSkip()
        val menu = javaClass.getResourceAsStream("/menu.jpg")?.use { it.readBytes() }
        val bottle = javaClass.getResourceAsStream("/bottle.jpg")?.use { it.readBytes() }
        assumeNotNull("Put menu.jpg or bottle.jpg in app/src/test/resources to run this", menu ?: bottle)

        val candidates =
            (System.getenv("OPENAI_COMPARE")?.takeIf { it.isNotBlank() } ?: DEFAULT_CANDIDATES)
                .split(",")
                .map(::parseModelChoice)

        val results = mutableListOf<Result>()
        for (candidate in candidates) {
            println("=== ${candidate.model} at ${candidate.reasoningEffort.name.lowercase()} effort ===")
            // Every request uses the candidate, so each kind of request can be judged on its own.
            val models = OpenAiModels(candidate, candidate, candidate, candidate, candidate)
            if (menu != null) results += run(api, models, candidate, "menu") { it.recommendFromMenu(menu) }
            if (bottle != null) results += run(api, models, candidate, "bottle") { it.describeWineBottle(bottle) }
        }

        println("=== Summary ===")
        results.forEach {
            println(
                "${it.candidate.model}:${it.candidate.reasoningEffort.name.lowercase()} | ${it.photo} | ${it.millis} ms | ${it.outcome}"
            )
        }
        assertTrue("None of the models worked; see the output above", results.any { !it.outcome.startsWith("FAILED") })
    }

    /** One candidate on one photo. A failure is reported and the comparison goes on to the next. */
    private suspend fun run(
        api: OpenAiApi,
        models: OpenAiModels,
        candidate: ModelChoice,
        photo: String,
        ask: suspend (OpenAiWineAssistantRepository) -> String,
    ): Result {
        // With the Burgundy focus on, the wines read are looked up, which is how they get recorded and listed here.
        val knowledge = RecordingKnowledgeBase()
        val repository =
            OpenAiWineAssistantRepository(api, knowledge, FakeSettingsRepository(burgundyFocus = true), models)
        var outcome: String
        val millis = measureTimeMillis {
            outcome =
                try {
                    val reply = ask(repository)
                    println("--- $photo: read ${knowledge.queries.size} wine(s)")
                    knowledge.queries.forEach { println("      $it") }
                    println("--- $photo: reply\n$reply")
                    "read ${knowledge.queries.size} wine(s)"
                } catch (e: Exception) {
                    println("--- $photo: FAILED with $e")
                    "FAILED: ${e::class.simpleName}"
                }
        }
        return Result(candidate, photo, millis, outcome)
    }

    private companion object {
        const val DEFAULT_CANDIDATES = "gpt-6-luna:low,gpt-6-luna:medium,gpt-6.1-terra:low"
    }
}
