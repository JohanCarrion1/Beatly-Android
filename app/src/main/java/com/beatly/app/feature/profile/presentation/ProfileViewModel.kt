package com.beatly.app.feature.profile.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beatly.app.core.domain.repository.PlaylistRepository
import com.beatly.app.core.domain.session.SessionManager
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class ProfileViewModel(
    private val sessionManager: SessionManager,
    private val playlistRepository: PlaylistRepository,
) : ViewModel() {

    val email: StateFlow<String?> = sessionManager.email

    val displayName: StateFlow<String?> = sessionManager.displayName

    val photoUrl: StateFlow<String?> = sessionManager.photoUrl

    fun createPlaylist(name: String) {
        val clean = name.trim()
        if (clean.isBlank()) return
        viewModelScope.launch { playlistRepository.createPlaylist(clean) }
    }

    fun logOut() {
        viewModelScope.launch { sessionManager.logOut() }
    }
}
