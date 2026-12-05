package com.beatly.app.feature.auth.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beatly.app.BuildConfig
import com.beatly.app.core.data.auth.AuthStatus
import com.beatly.app.core.data.auth.SupabaseAuth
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
    private val supabaseAuth: SupabaseAuth,
) : ViewModel() {

    val isLoggedIn: StateFlow<Boolean> = sessionManager.isLoggedIn
    val isReady: StateFlow<Boolean> = sessionManager.isReady

    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            supabaseAuth.status.collect { status ->
                _uiState.update {
                    when (status) {
                        AuthStatus.Idle -> it.copy(isLoading = false)
                        AuthStatus.Working -> it.copy(isLoading = true, error = null)
                        is AuthStatus.Failed -> it.copy(isLoading = false, error = status.message)
                    }
                }
            }
        }
    }

    /** La dirección de Google (vía Supabase) que debe abrir el navegador; null si no se puede. */
    fun googleLoginUrl(): String? = supabaseAuth.startUrl()

    /** Termina el inicio de sesión nativo: cambia el ID token de Google por la sesión de Supabase. */
    fun googleIdToken(idToken: String, nonce: String) {
        viewModelScope.launch { supabaseAuth.signInWithIdToken(idToken, nonce) }
    }

    fun onGoogleCancelled() = supabaseAuth.reportFailure("Cancelaste el inicio de sesión")

    fun onBrowserMissing() = supabaseAuth.reportFailure("No se pudo abrir el navegador")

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
