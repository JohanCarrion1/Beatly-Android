package com.beatly.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beatly.app.core.navigation.MainScreen
import com.beatly.app.feature.auth.presentation.AuthViewModel
import com.beatly.app.feature.auth.presentation.LoginScreen
import org.koin.androidx.compose.koinViewModel

@Composable
fun BeatlyRoot() {
    val authViewModel: AuthViewModel = koinViewModel()
    val isReady by authViewModel.isReady.collectAsStateWithLifecycle()
    val isLoggedIn by authViewModel.isLoggedIn.collectAsStateWithLifecycle()
    val uiState by authViewModel.uiState.collectAsStateWithLifecycle()

    // The splash screen stays up until the saved session is known: no login flash for signed-in users.
    if (!isReady) return

    if (isLoggedIn) {
        MainScreen()
    } else {
        LoginScreen(
            state = uiState,
            onEmailChange = authViewModel::onEmailChange,
            onPasswordChange = authViewModel::onPasswordChange,
            onLogin = authViewModel::login,
            onGoogleLogin = authViewModel::loginWithGoogle,
        )
    }
}
