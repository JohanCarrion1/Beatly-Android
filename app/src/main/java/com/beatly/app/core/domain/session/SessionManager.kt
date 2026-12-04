package com.beatly.app.core.domain.session

import kotlinx.coroutines.flow.StateFlow

interface SessionManager {
    val isLoggedIn: StateFlow<Boolean>

    /** False until the saved session has been read; before that [isLoggedIn] is not reliable. */
    val isReady: StateFlow<Boolean>
    val email: StateFlow<String?>
    val displayName: StateFlow<String?>
    val photoUrl: StateFlow<String?>

    suspend fun logIn(email: String)

    /** Simulated Google sign-in: persists the account name/photo locally (no OAuth involved). */
    suspend fun logInWithGoogle(displayName: String, email: String, photoUrl: String?)

    suspend fun logOut()
}
