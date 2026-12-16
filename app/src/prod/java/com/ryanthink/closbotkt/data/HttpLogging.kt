package com.ryanthink.closbotkt.data

import com.ryanthink.closbotkt.BuildConfig
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import timber.log.Timber

/**
 * In debug builds, logs one line for each request and one for each response (method, URL, status and time) through
 * Timber under the tag "HTTP". Release builds are left alone.
 *
 * The level is deliberately `BASIC`: `BODY` would log the whole menu photo and every prompt. The headers that carry the
 * API keys are redacted in case someone raises the level to `HEADERS` while debugging.
 */
fun OkHttpClient.Builder.addDebugHttpLogging(): OkHttpClient.Builder {
    if (!BuildConfig.DEBUG) return this
    val logging = HttpLoggingInterceptor { message ->
        Timber.tag("HTTP").d(message)
    }
        .apply {
            level = HttpLoggingInterceptor.Level.BASIC
            redactHeader("Authorization")
            redactHeader("Api-Key")
        }
    return addInterceptor(logging)
}
