package com.beatly.app.core.domain.model

// Adapted from AudioQualityFormat in N-Zik (N-Zik Group, GPL-3.0).
enum class AudioQuality(val label: String) {
    AUTO("Automática"),
    HIGH("Alta"),
    LOW("Ahorro de datos");

    fun prefersLowBitrate(restrictedNetwork: Boolean): Boolean =
        this == LOW || (this == AUTO && restrictedNetwork)
}
