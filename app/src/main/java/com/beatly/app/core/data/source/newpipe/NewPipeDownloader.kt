package com.beatly.app.core.data.source.newpipe

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request as OkHttpRequest
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * [Downloader] implementation for the NewPipe Extractor, backed by OkHttp.
 *
 * NewPipe routes every network call it needs (search, player JS, stream URLs) through this object,
 * so it must follow redirects and keep cookies in memory (YouTube sets a consent/visitor cookie
 * that later requests rely on). No fixed `User-Agent` is forced because NewPipe sets its own
 * browser-like headers per request.
 */
class NewPipeDownloader : Downloader() {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .callTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .cookieJar(MemoryCookieJar())
        .build()

    @Throws(IOException::class, ReCaptchaException::class)
    override fun execute(request: Request): Response {
        val method = request.httpMethod()
        val data = request.dataToSend()
        val body = if (data != null && data.isNotEmpty()) data.toRequestBody() else null

        val builder = OkHttpRequest.Builder()
            .url(request.url())
            .method(method, body)
        request.headers().forEach { (name, values) ->
            values.forEach { value -> builder.addHeader(name, value) }
        }

        client.newCall(builder.build()).execute().use { response ->
            val finalUrl = response.request.url.toString()
            if (response.code == HTTP_TOO_MANY_REQUESTS || finalUrl.contains("/sorry/")) {
                throw ReCaptchaException("reCaptcha challenge requested", request.url())
            }
            return Response(
                response.code,
                response.message,
                response.headers.toMultimap(),
                response.body?.string(),
                finalUrl,
            )
        }
    }

    /** Minimal in-memory cookie store; enough to persist YouTube's consent/visitor cookies. */
    private class MemoryCookieJar : CookieJar {
        private val store = HashMap<String, MutableList<Cookie>>()

        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            synchronized(store) {
                val list = store.getOrPut(url.host) { mutableListOf() }
                cookies.forEach { cookie ->
                    list.removeAll { it.name == cookie.name }
                    list.add(cookie)
                }
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> =
            synchronized(store) {
                store[url.host]?.filter { it.matches(url) }.orEmpty()
            }
    }

    private companion object {
        const val TIMEOUT_SECONDS = 15L
        const val HTTP_TOO_MANY_REQUESTS = 429
    }
}
