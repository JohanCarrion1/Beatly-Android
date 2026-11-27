package com.beatly.app.core.data.connectivity

import com.beatly.app.core.common.NetworkConstants
import com.beatly.app.core.domain.model.Track
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/** Check a small GET range; a JSON error page or expired URL must not win the resolver race. */
class AudioStreamVerifier(client: OkHttpClient) {
    private val client = client.newBuilder().cache(null)
        .callTimeout(10, TimeUnit.SECONDS).build()

    suspend fun isPlayable(track: Track): Boolean = suspendCancellableCoroutine { continuation ->
        val request = runCatching {
            Request.Builder().url(track.audioUrl)
                .header("Range", "bytes=0-1023")
                .header("User-Agent", NetworkConstants.USER_AGENT)
                .header("Accept", "*/*").build()
        }.getOrNull()
        if (request == null) {
            continuation.resume(false)
            return@suspendCancellableCoroutine
        }
        val call = client.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resume(false)
            }
            override fun onResponse(call: Call, response: Response) {
                val valid = runCatching { response.use {
                    if (!it.isSuccessful) return@use false
                    val type = it.header("Content-Type").orEmpty().lowercase()
                    if (type.contains("html") || type.contains("json") || type.startsWith("text/")) return@use false
                    val input = it.body?.byteStream() ?: return@use false
                    val bytes = ByteArray(16)
                    val count = input.read(bytes)
                    if (count < 4) return@use false
                    val prefix = bytes.copyOf(count).toString(Charsets.ISO_8859_1)
                    if (prefix.trimStart().startsWith("<") || prefix.trimStart().startsWith("{")) return@use false
                    type.startsWith("audio/") || type.contains("mp4") ||
                        prefix.startsWith("ID3") || prefix.startsWith("OggS") ||
                        prefix.contains("ftyp") || prefix.startsWith("RIFF") ||
                        ((bytes[0].toInt() and 0xff) == 0xff && (bytes[1].toInt() and 0xe0) == 0xe0) ||
                        bytes.take(4) == listOf(0x1a.toByte(), 0x45.toByte(), 0xdf.toByte(), 0xa3.toByte())
                } }.getOrDefault(false)
                if (continuation.isActive) continuation.resume(valid)
            }
        })
    }
}
