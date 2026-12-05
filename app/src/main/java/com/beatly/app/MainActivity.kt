package com.beatly.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.beatly.app.core.data.auth.SupabaseAuth
import com.beatly.app.core.designsystem.BeatlyTheme
import com.beatly.app.core.domain.session.SessionManager
import org.koin.android.ext.android.inject

class MainActivity : ComponentActivity() {
    private val session: SessionManager by inject()
    private val supabaseAuth: SupabaseAuth by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { !session.isReady.value }
        enableEdgeToEdge()
        requestLegacyStoragePermission()
        if (savedInstanceState == null) handleAuthCallback(intent)
        setContent {
            BeatlyTheme {
                BeatlyRoot()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAuthCallback(intent)
    }

    /** Vuelta del navegador tras elegir la cuenta de Google: beatly://auth-callback?code=... */
    private fun handleAuthCallback(intent: Intent?) {
        val url = intent?.dataString
        if (supabaseAuth.isCallback(url)) supabaseAuth.handleCallback(url!!)
    }

    /**
     * On API < 29 the system DownloadManager needs WRITE_EXTERNAL_STORAGE to save into the public
     * "Descargas" folder. On API 29+ (scoped storage) no permission is required.
     */
    private fun requestLegacyStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return
        val permission = Manifest.permission.WRITE_EXTERNAL_STORAGE
        if (ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED) {
            return
        }
        ActivityCompat.requestPermissions(this, arrayOf(permission), STORAGE_REQUEST_CODE)
    }

    private companion object {
        const val STORAGE_REQUEST_CODE = 1001
    }
}
