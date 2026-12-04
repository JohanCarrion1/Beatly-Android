package com.beatly.app.feature.auth.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beatly.app.BuildConfig
import com.beatly.app.core.domain.session.SessionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LoginUiState(
    val email: String = "",
    val password: String = "",
    val error: String? = null,
    val isLoading: Boolean = false,
) {
    val canSubmit: Boolean
        get() = email.isNotBlank() && password.isNotBlank()
}

class AuthViewModel(
    private val sessionManager: SessionManager,
) : ViewModel() {

    val isLoggedIn: StateFlow<Boolean> = sessionManager.isLoggedIn
    val isReady: StateFlow<Boolean> = sessionManager.isReady

    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    fun onEmailChange(value: String) {
        _uiState.update { it.copy(email = value, error = null) }
    }

    fun onPasswordChange(value: String) {
        _uiState.update { it.copy(password = value, error = null) }
    }

    fun login() {
        val state = _uiState.value
        if (!state.canSubmit || state.isLoading) return
        _uiState.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            if (isValid(state.email, state.password)) {
                sessionManager.logIn(state.email.trim())
            } else {
                _uiState.update {
                    it.copy(isLoading = false, error = "Credenciales incorrectas")
                }
            }
        }
    }

    fun logout() {
        viewModelScope.launch { sessionManager.logOut() }
    }

    /** Signs in with a locally chosen Google account (simulated, no external configuration needed). */
    fun loginWithGoogle(account: GoogleAccount) {
        if (_uiState.value.isLoading) return
        _uiState.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            sessionManager.logInWithGoogle(account.displayName, account.email, account.photoUrl)
        }
    }

    private fun isValid(email: String, password: String): Boolean {
        val defaultEmail = BuildConfig.AUTH_DEFAULT_EMAIL.trim()
        val defaultPassword = BuildConfig.AUTH_DEFAULT_PASSWORD
        return if (defaultEmail.isBlank() || defaultPassword.isBlank()) {
            email.isNotBlank() && password.isNotBlank()
        } else {
            email.trim().equals(defaultEmail, ignoreCase = true) && password == defaultPassword
        }
    }
}
