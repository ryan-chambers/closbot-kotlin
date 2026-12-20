package com.ryanthink.closbotkt.data.assistant.openai

import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

/** How long to wait for OpenAI to answer before giving up. */
const val OPENAI_READ_TIMEOUT_SECONDS = 120L

/**
 * Lets OpenAI take its time. The replies are not streamed, so the app waits in silence while the model thinks and
 * writes the whole answer, and a reasoning model reading a photo of a long wine list can take much longer than OkHttp's
 * default of 10 seconds.
 */
fun OkHttpClient.Builder.allowSlowOpenAiReplies(): OkHttpClient.Builder =
    readTimeout(OPENAI_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
