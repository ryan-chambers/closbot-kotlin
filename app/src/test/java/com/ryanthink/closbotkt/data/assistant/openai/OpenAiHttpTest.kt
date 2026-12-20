package com.ryanthink.closbotkt.data.assistant.openai

import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The waiting time for OpenAI's replies (see [allowSlowOpenAiReplies]). */
class OpenAiHttpTest {

    @Test
    fun `a reply may take much longer than OkHttp's default of 10 seconds`() {
        val client = OkHttpClient.Builder().allowSlowOpenAiReplies().build()

        assertTrue(client.readTimeoutMillis >= TimeUnit.SECONDS.toMillis(60))
        assertEquals(TimeUnit.SECONDS.toMillis(OPENAI_READ_TIMEOUT_SECONDS), client.readTimeoutMillis.toLong())
    }
}
