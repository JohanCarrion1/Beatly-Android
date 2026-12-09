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
    val isUnlocked by authViewModel.isUnlocked.collectAsStateWithLifecycle()

    if (isUnlocked) {
        MainScreen()
    } else {
        LoginScreen(onUnlocked = authViewModel::unlock)
    }
}
