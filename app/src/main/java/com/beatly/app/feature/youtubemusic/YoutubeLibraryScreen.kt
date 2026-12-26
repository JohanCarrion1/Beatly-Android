package com.beatly.app.feature.youtubemusic

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beatly.app.core.data.youtube.YOUTUBE_READONLY
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.component.ArtworkImage
import com.beatly.app.core.designsystem.component.BeatlyTopBar
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope

@Composable
internal fun YoutubeLibraryScreen(viewModel: YoutubeLibraryViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val authorization = remember(context) { Identity.getAuthorizationClient(context) }
    fun clearToken(token: String) = authorization.clearToken(ClearTokenRequest.builder().setToken(token).build())
    fun openLink(url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No hay una aplicación para abrir este enlace.", Toast.LENGTH_SHORT).show()
        }
    }

    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val data = result.data
        if (result.resultCode != Activity.RESULT_OK || data == null) {
            viewModel.authorizationFailed(null)
        } else {
            try {
                val grant = authorization.getAuthorizationResultFromIntent(data)
                viewModel.authorize(grant.accessToken, grant.grantedScopes.orEmpty())
            } catch (_: ApiException) {
                viewModel.authorizationFailed("No se pudo completar la autorización de Google.")
            }
        }
    }

    fun requestAuthorization() {
        if (!viewModel.state.value.authorizing) return
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(YOUTUBE_READONLY)))
            .build()
        authorization.authorize(request)
            .addOnSuccessListener { result ->
                if (!viewModel.state.value.authorizing) return@addOnSuccessListener
                val pending = result.pendingIntent
                when {
                    result.hasResolution() && pending != null -> consent.launch(IntentSenderRequest.Builder(pending).build())
                    result.hasResolution() -> viewModel.authorizationFailed("Google no pudo abrir la pantalla de permisos.")
                    else -> viewModel.authorize(result.accessToken, result.grantedScopes.orEmpty())
                }
            }
            .addOnFailureListener {
                viewModel.authorizationFailed("No se pudo conectar con Google. Revisa tu cuenta y Google Play Services.")
            }
            .addOnCanceledListener { viewModel.authorizationFailed(null) }
    }

    val back = { if (state.title != null) viewModel.showPlaylists() else onBack() }
    BackHandler(enabled = state.title != null) { back() }

    Column(Modifier.fillMaxSize()) {
        BeatlyTopBar(
            title = state.title ?: "YouTube Music",
            navigationIcon = Icons.AutoMirrored.Filled.ArrowBack,
            onNavigationClick = back,
            actions = {
                if (state.connected && state.title == null) {
                    TextButton(onClick = {
                        viewModel.disconnect()?.let { clearToken(it) }
                    }) { Text("Desconectar") }
                }
            },
        )
        if (!state.connected) {
            Column(
                modifier = Modifier.padding(Dimens.SpaceLg),
                verticalArrangement = Arrangement.spacedBy(Dimens.SpaceSm),
            ) {
                Text("Consulta las playlists disponibles para tu cuenta de YouTube y ábrelas en YouTube Music.")
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                TextButton(enabled = !state.authorizing, onClick = {
                    if (!viewModel.beginAuthorization()) return@TextButton
                    val rejected = viewModel.takeRejectedToken()
                    if (rejected == null) requestAuthorization()
                    else clearToken(rejected).addOnCompleteListener { requestAuthorization() }
                }) { Text(if (state.authorizing) "Conectando…" else "Conectar cuenta de Google") }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(state.entries, key = { it.id }) { entry ->
                    val open = { openLink(entry.youtubeMusicUrl) }
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .clickable { if (entry.playlist) viewModel.showTracks(entry) else open() }
                            .padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceMd),
                    ) {
                        ArtworkImage(entry.artwork, null, Modifier.size(Dimens.ArtworkSm), cacheOnDisk = false)
                        Column(Modifier.weight(1f)) {
                            Text(entry.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (entry.subtitle.isNotBlank()) {
                                Text(entry.subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (entry.playlist) {
                            IconButton(onClick = open) {
                                Icon(Icons.AutoMirrored.Outlined.OpenInNew, "Abrir ${entry.title} en YouTube Music")
                            }
                        }
                    }
                }
                item {
                    Column(Modifier.padding(Dimens.SpaceMd)) {
                        when {
                            state.loading -> CircularProgressIndicator()
                            state.error != null -> {
                                Text(state.error.orEmpty(), color = MaterialTheme.colorScheme.error)
                                state.configurationUrl?.let { url ->
                                    TextButton(onClick = { openLink(url) }) { Text("Abrir Google Cloud") }
                                }
                                TextButton(onClick = viewModel::retry) { Text("Reintentar") }
                            }
                            state.more -> TextButton(onClick = viewModel::loadMore) { Text("Ver más") }
                            state.entries.isEmpty() -> Text(if (state.title == null) "Esta cuenta no tiene playlists disponibles." else "Esta playlist no tiene canciones disponibles.")
                        }
                    }
                }
            }
        }
    }
}
