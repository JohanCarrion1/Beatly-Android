package com.beatly.app.feature.auth.presentation

import androidx.lifecycle.ViewModel
import com.beatly.app.core.domain.session.SessionManager

class AuthViewModel(
    private val sessionManager: SessionManager,
) : ViewModel() {

    val isUnlocked = sessionManager.isUnlocked

    fun unlock() = sessionManager.unlock()
}
