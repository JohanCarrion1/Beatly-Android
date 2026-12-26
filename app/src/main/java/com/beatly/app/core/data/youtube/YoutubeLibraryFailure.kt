package com.beatly.app.core.data.youtube

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import retrofit2.HttpException

internal const val YOUTUBE_READONLY = "https://www.googleapis.com/auth/youtube.readonly"

internal fun hasYoutubeLibraryScope(scopes: Collection<String>): Boolean = scopes.any {
    it == YOUTUBE_READONLY || it == "https://www.googleapis.com/auth/youtube" ||
        it == "https://www.googleapis.com/auth/youtube.force-ssl"
}

internal data class YoutubeLibraryFailure(
    val message: String,
    val requiresReauthorization: Boolean = false,
    val configurationUrl: String? = null,
)

internal fun HttpException.toYoutubeLibraryFailure(): YoutubeLibraryFailure {
    val body = runCatching {
        response()?.errorBody()?.use { error ->
            val source = error.source()
            if (source.request(MAX_ERROR_BYTES + 1)) null else source.readUtf8()
        }
    }.getOrNull()
    return youtubeLibraryFailure(code(), body)
}

internal fun youtubeLibraryFailure(status: Int, body: String?): YoutubeLibraryFailure {
    val error = body?.let {
        runCatching { errorJson.decodeFromString(ErrorEnvelope.serializer(), it).error }.getOrNull()
    }
    val reasons = error?.errors.orEmpty().mapNotNull(ErrorReason::reason) +
        error?.details.orEmpty().mapNotNull(ErrorReason::reason)
    return when {
        "SERVICE_DISABLED" in reasons || "accessNotConfigured" in reasons || "serviceDisabled" in reasons -> {
            val project = error?.details.orEmpty().firstNotNullOfOrNull { detail ->
                detail.metadata["consumer"]?.let { consumerProject.matchEntire(it)?.groupValues?.get(1) }
            }
            YoutubeLibraryFailure(
                message = project?.let { "YouTube Data API v3 está deshabilitada en el proyecto $it de Google Cloud." }
                    ?: "Habilita YouTube Data API v3 en el proyecto de Google Cloud de Mellow.",
                configurationUrl = API_LIBRARY + (project?.let { "?project=$it" } ?: ""),
            )
        }
        "ACCESS_TOKEN_SCOPE_INSUFFICIENT" in reasons || "insufficientPermissions" in reasons ->
            YoutubeLibraryFailure("Google no concedió acceso de lectura a YouTube. Vuelve a vincular tu cuenta y acepta el permiso para consultar las playlists.", true)
        "youtubeSignupRequired" in reasons ->
            YoutubeLibraryFailure("Esta cuenta necesita un canal de YouTube para consultar sus playlists. Vincula una cuenta que tenga canal.", true)
        status == 429 || "quotaExceeded" in reasons || "dailyLimitExceeded" in reasons || "rateLimitExceeded" in reasons ->
            YoutubeLibraryFailure("Se alcanzó el límite de consultas de YouTube. Vuelve a intentarlo más tarde.")
        status == 401 -> YoutubeLibraryFailure("La autorización de YouTube caducó. Vuelve a vincular tu cuenta.", true)
        status == 403 -> YoutubeLibraryFailure("YouTube rechazó la consulta de playlists (403). Comprueba el acceso de la cuenta y del proyecto.")
        else -> YoutubeLibraryFailure("No se pudo cargar la biblioteca de YouTube ($status). Inténtalo de nuevo.")
    }
}

@Serializable
private data class ErrorEnvelope(val error: ErrorData? = null)

@Serializable
private data class ErrorData(val errors: List<ErrorReason> = emptyList(), val details: List<ErrorReason> = emptyList())

@Serializable
private data class ErrorReason(val reason: String? = null, val metadata: Map<String, String> = emptyMap())

private val errorJson = Json { ignoreUnknownKeys = true }
private val consumerProject = Regex("projects/([0-9]{1,20})")
private const val MAX_ERROR_BYTES = 16_384L
private const val API_LIBRARY = "https://console.cloud.google.com/apis/library/youtube.googleapis.com"
