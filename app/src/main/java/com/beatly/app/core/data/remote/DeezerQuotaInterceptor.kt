package com.beatly.app.core.data.remote

import okhttp3.CacheControl
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Deezer allows about 50 requests per 5 seconds and answers the excess with HTTP 200 and an error
 * body, which looked like "this artist has no songs". Wait a moment and ask again.
 */
class DeezerQuotaInterceptor(
    private val delayMs: Long = 1_500L,
    private val host: String = "api.deezer.com",
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        var request = chain.request()
        var response = chain.proceed(request)
        if (request.url.host != host) return response
        var attempt = 0
        while (attempt < MAX_RETRIES && response.isQuotaError()) {
            attempt++
            response.close()
            try {
                Thread.sleep(delayMs * attempt)
            } catch (interrupted: InterruptedException) {
                Thread.currentThread().interrupt()
                throw java.io.IOException("Cancelado", interrupted)
            }
            request = request.newBuilder().cacheControl(CacheControl.FORCE_NETWORK).build()
            response = chain.proceed(request)
        }
        return response
    }

    private fun Response.isQuotaError(): Boolean {
        val start = peekBody(PEEK_BYTES).string()
        return start.startsWith("{\"error\"") && start.contains("\"code\":4")
    }

    private companion object {
        const val MAX_RETRIES = 2
        const val PEEK_BYTES = 256L
    }
}
