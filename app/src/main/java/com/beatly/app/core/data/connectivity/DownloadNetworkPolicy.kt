package com.beatly.app.core.data.connectivity

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build

// Adapted from NetworkQualityHelper in N-Zik (N-Zik Group, GPL-3.0).
internal fun preferSmallerDownloads(context: Context): Boolean {
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
    return try {
        val capabilities = manager.getNetworkCapabilities(manager.activeNetwork)
        val roaming = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING) == false
        } else {
            @Suppress("DEPRECATION")
            manager.activeNetworkInfo?.isRoaming == true
        }
        roaming || manager.isActiveNetworkMetered ||
            manager.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
    } catch (_: SecurityException) {
        false
    }
}
