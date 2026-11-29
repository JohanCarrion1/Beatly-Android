package com.beatly.app.core.data.download

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.beatly.app.core.common.NetworkConstants
import com.beatly.app.core.domain.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

/** Baja la portada de una canción y la deja como un JPEG cuadrado, que es lo que todos entienden. */
class CoverFetcher(client: OkHttpClient) {
    private val client = client.newBuilder().callTimeout(15, TimeUnit.SECONDS).build()

    /** Null si ninguna dirección entrega una imagen válida. */
    suspend fun fetch(track: Track): ByteArray? = withContext(Dispatchers.IO) {
        CoverArt.candidates(track.id, track.artworkUrl).firstNotNullOfOrNull { url ->
            runCatching { download(url)?.let { squareJpeg(url, it) } }.getOrNull()
        }
    }

    private fun download(url: String): ByteArray? {
        val request = Request.Builder().url(url).header("User-Agent", NetworkConstants.USER_AGENT).build()
        return client.newCall(request).execute().use { response ->
            if (response.isSuccessful) response.body?.bytes() else null
        }
    }

    private fun squareJpeg(url: String, image: ByteArray): ByteArray? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(image, 0, image.size, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        var sample = 1
        while (minOf(options.outWidth, options.outHeight) / sample >= MAX_SIZE * 2) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(
            image, 0, image.size, BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: return null
        val crop = CoverArt.square(url, decoded.width, decoded.height)
        var cover = Bitmap.createBitmap(decoded, crop.left, crop.top, crop.size, crop.size)
        if (crop.size > MAX_SIZE) cover = Bitmap.createScaledBitmap(cover, MAX_SIZE, MAX_SIZE, true)
        val output = ByteArrayOutputStream()
        return if (cover.compress(Bitmap.CompressFormat.JPEG, 90, output)) output.toByteArray() else null
    }

    private companion object {
        const val MAX_SIZE = 800
    }
}
