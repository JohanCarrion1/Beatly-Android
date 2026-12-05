package com.beatly.app

import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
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
    val context = LocalContext.current

    if (isLoggedIn) {
        MainScreen()
    } else {
        LoginScreen(
            state = uiState,
            onEmailChange = authViewModel::onEmailChange,
            onPasswordChange = authViewModel::onPasswordChange,
            onLogin = authViewModel::login,
            onGoogleLogin = {
                authViewModel.googleLoginUrl()?.let { url ->
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        .onFailure { authViewModel.onBrowserMissing() }
                }
            },
        )
    }
}
