package com.beatly.app.feature.auth.presentation

import android.app.Activity
import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import com.beatly.app.R
import com.beatly.app.core.designsystem.Background
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.component.BeatlyButton

@Composable
fun LoginScreen(
    onUnlocked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var isPromptOpen by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val unlockLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val wasPromptOpen = isPromptOpen
        isPromptOpen = false
        if (wasPromptOpen && result.resultCode == Activity.RESULT_OK) {
            onUnlocked()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Background)
            .systemBarsPadding()
            .padding(horizontal = Dimens.SpaceLg),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_splash_logo),
            contentDescription = null,
            modifier = Modifier.size(Dimens.ArtworkMd),
        )
        Spacer(Modifier.height(Dimens.SpaceLg))
        Text(
            text = "Beatly bloqueado",
            style = MaterialTheme.typography.headlineMedium,
        )
        Spacer(Modifier.height(Dimens.SpaceSm))
        Text(
            text = "Usa el PIN, patrón o contraseña de tu teléfono.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        error?.let { message ->
            Spacer(Modifier.height(Dimens.SpaceMd))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(Dimens.SpaceXl))
        BeatlyButton(
            text = "Desbloquear Beatly",
            onClick = {
                val intent = context.deviceCredentialIntent()
                if (intent == null) {
                    error = "Configura un PIN, patrón o contraseña en Ajustes de Android."
                } else {
                    error = null
                    isPromptOpen = true
                    try {
                        unlockLauncher.launch(intent)
                    } catch (_: ActivityNotFoundException) {
                        isPromptOpen = false
                        error = "Android no pudo abrir la verificación del dispositivo."
                    }
                }
            },
            enabled = !isPromptOpen,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Suppress("DEPRECATION")
private fun Context.deviceCredentialIntent(): Intent? {
    val keyguard = getSystemService(KeyguardManager::class.java) ?: return null
    if (!keyguard.isDeviceSecure) return null
    return keyguard.createConfirmDeviceCredentialIntent(
        "Desbloquear Beatly",
        "Confirma el bloqueo de pantalla del teléfono.",
    )
}
