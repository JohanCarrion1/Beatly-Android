package com.beatly.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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

}
