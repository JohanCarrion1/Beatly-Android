package com.beatly.app.core.data.download

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.beatly.app.core.common.NetworkConstants
import com.beatly.app.core.domain.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit

/** Baja la portada de una canción y la deja como un JPEG cuadrado, que es lo que todos entienden. */
class CoverFetcher(client: OkHttpClient) {
    private val client = client.newBuilder().callTimeout(15, TimeUnit.SECONDS).build()

    /** Null si ninguna dirección entrega una imagen válida. */
    suspend fun fetch(track: Track, resolvedArtworkUrl: String? = null): ByteArray? = withContext(Dispatchers.IO) {
        val candidates = (CoverArt.candidates(track.id, track.artworkUrl) +
            CoverArt.candidates(track.id, resolvedArtworkUrl)).distinct()
        candidates.firstNotNullOfOrNull { url ->
            currentCoroutineContext().ensureActive()
            runCatching { download(url)?.let { squareJpeg(url, it) } }.getOrNull()
        }.also { currentCoroutineContext().ensureActive() }
    }

    fun normalize(image: ByteArray): ByteArray? = squareJpeg("", image)

    private fun download(url: String): ByteArray? {
        val request = Request.Builder().url(url).header("User-Agent", NetworkConstants.USER_AGENT).build()
        return client.newCall(request).execute().use { response ->
            if (response.isSuccessful) response.body?.byteStream()?.readCoverBytes() else null
        }
    }

    private fun squareJpeg(url: String, image: ByteArray): ByteArray? {
        if (image.isEmpty() || image.size > MAX_COVER_BYTES) return null
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(image, 0, image.size, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        var sample = 1
        while (maxOf(options.outWidth, options.outHeight) / sample >= MAX_SIZE * 2) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(
            image, 0, image.size, BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: return null
        val crop = CoverArt.square(url, decoded.width, decoded.height)
        val cropped = Bitmap.createBitmap(decoded, crop.left, crop.top, crop.size, crop.size)
        if (cropped !== decoded) decoded.recycle()
        val cover = if (crop.size > MAX_SIZE) Bitmap.createScaledBitmap(cropped, MAX_SIZE, MAX_SIZE, true) else cropped
        if (cover !== cropped) cropped.recycle()
        return try {
            val output = ByteArrayOutputStream()
            if (cover.compress(Bitmap.CompressFormat.JPEG, 88, output)) output.toByteArray() else null
        } finally {
            cover.recycle()
        }
    }

    private companion object {
        const val MAX_SIZE = 800
    }
}

private const val MAX_COVER_BYTES = 5 * 1024 * 1024

internal fun InputStream.readCoverBytes(): ByteArray? {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    while (true) {
        val count = read(buffer)
        if (count < 0) return output.toByteArray()
        if (output.size() + count > MAX_COVER_BYTES) return null
        output.write(buffer, 0, count)
    }
}
