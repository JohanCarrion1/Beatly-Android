package com.beatly.app.feature.auth.presentation

/**
 * A Google account offered by the simulated sign-in flow. This is a local-only representation: the
 * app never talks to Google OAuth, it simply persists the chosen name/photo as the session.
 */
data class GoogleAccount(
    val displayName: String,
    val email: String,
    val photoUrl: String? = null,
)
