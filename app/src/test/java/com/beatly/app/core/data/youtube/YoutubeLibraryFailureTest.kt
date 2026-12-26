package com.beatly.app.core.data.youtube

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response

class YoutubeLibraryFailureTest {
    @Test
    fun disabledApiIdentifiesTheConsumingProject() {
        val body = """
            {"error":{"code":403,"details":[{"@type":"type.googleapis.com/google.rpc.ErrorInfo",
            "reason":"SERVICE_DISABLED","metadata":{"consumer":"projects/12345678",
            "activationUrl":"https://untrusted.example/other"}}]}}
        """.trimIndent()
        val response = Response.error<YoutubePage>(403, body.toResponseBody("application/json".toMediaType()))
        val failure = HttpException(response).toYoutubeLibraryFailure()

        assertTrue(failure.message.contains("12345678"))
        assertEquals("https://console.cloud.google.com/apis/library/youtube.googleapis.com?project=12345678", failure.configurationUrl)
        assertFalse(failure.requiresReauthorization)
    }

    @Test
    fun oldGoogleErrorFormatStillOffersTheApiConfiguration() {
        val failure = youtubeLibraryFailure(403, """{"error":{"errors":[{"reason":"accessNotConfigured"}]}}""")
        assertEquals("https://console.cloud.google.com/apis/library/youtube.googleapis.com", failure.configurationUrl)
    }

    @Test
    fun missingScopeRequiresAReplacementToken() {
        val failure = youtubeLibraryFailure(403, """{"error":{"details":[{"reason":"ACCESS_TOKEN_SCOPE_INSUFFICIENT"}]}}""")
        assertTrue(failure.requiresReauthorization)
        assertNull(failure.configurationUrl)
    }

    @Test
    fun quotaAndMissingChannelAreReportedSeparately() {
        val quota = youtubeLibraryFailure(403, """{"error":{"errors":[{"reason":"quotaExceeded"}]}}""")
        val channel = youtubeLibraryFailure(401, """{"error":{"errors":[{"reason":"youtubeSignupRequired"}]}}""")

        assertTrue(quota.message.contains("límite"))
        assertFalse(quota.requiresReauthorization)
        assertTrue(channel.message.contains("canal"))
        assertTrue(channel.requiresReauthorization)
    }

    @Test
    fun opaque403KeepsTheSessionAndOmitsTheResponseBody() {
        val failure = youtubeLibraryFailure(403, "<html>raw response</html>")
        assertTrue(failure.message.contains("403"))
        assertFalse(failure.message.contains("raw response"))
        assertFalse(failure.requiresReauthorization)
        assertNull(failure.configurationUrl)
    }

    @Test
    fun signInScopesAloneDoNotAuthorizePlaylistAccess() {
        assertFalse(hasYoutubeLibraryScope(listOf("openid", "email", "profile")))
        assertTrue(hasYoutubeLibraryScope(listOf("openid", YOUTUBE_READONLY)))
        assertTrue(hasYoutubeLibraryScope(listOf("https://www.googleapis.com/auth/youtube")))
    }
}
