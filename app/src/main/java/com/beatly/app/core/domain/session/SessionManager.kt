package com.beatly.app.core.domain.session

import kotlinx.coroutines.flow.StateFlow

interface SessionManager {
    val isUnlocked: StateFlow<Boolean>
    val email: StateFlow<String?>
    val displayName: StateFlow<String?>
    val photoUrl: StateFlow<String?>

    fun unlock()

    fun lock()
}
