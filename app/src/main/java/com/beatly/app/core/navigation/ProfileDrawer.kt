package com.beatly.app.core.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import com.beatly.app.R
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.beatly.app.core.designsystem.Background
import com.beatly.app.core.designsystem.OnBackground
import com.beatly.app.core.designsystem.OnSurfaceVariant
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.designsystem.Secondary
import com.beatly.app.core.designsystem.component.UserAvatar

/** Returns the readable account name when a profile has no display name. */
fun displayNameFromEmail(email: String?): String {
    val local = email?.substringBefore('@')?.trim().orEmpty()
    if (local.isBlank()) return "Usuario"
    return local
        .split('.', '_', '-', '+')
        .filter { it.isNotBlank() }
        .joinToString(" ") { part -> part.replaceFirstChar { it.uppercase() } }
        .ifBlank { "Usuario" }
}

@Composable
fun ProfileDrawer(
    userName: String,
    photoUrl: String?,
    subtitle: String,
    onClose: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenStats: () -> Unit,
    onOpenNotifications: () -> Unit,
    onShare: () -> Unit,
    onSync: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    ModalDrawerSheet(
        modifier = modifier.widthIn(max = 410.dp).fillMaxWidth(0.88f),
        drawerContainerColor = Background,
        drawerContentColor = OnBackground,
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Tu perfil", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold)
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Cerrar perfil") }
            }
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                    .background(Brush.linearGradient(listOf(Primary.copy(alpha = 0.20f), MaterialTheme.colorScheme.surface)))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                UserAvatar(name = userName, photoUrl = photoUrl, size = 52.dp)
                Text(userName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = OnSurfaceVariant)
                if (onSync != null) {
                    DrawerOption(Icons.Filled.Sync, "Sincronizar biblioteca", onSync)
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DrawerOption(Icons.Filled.History, "Escuchas recientes", onOpenHistory)
                DrawerOption(Icons.Filled.BarChart, "Estadísticas de escucha", onOpenStats)
                DrawerOption(Icons.Outlined.Notifications, "Notificaciones", onOpenNotifications)
                DrawerOption(Icons.Outlined.Settings, "Configuración", onOpenSettings)
                DrawerOption(Icons.Filled.Share, stringResource(R.string.app_share, stringResource(R.string.app_name)), onShare)
            }
        }
    }
}

@Composable
private fun DrawerOption(icon: ImageVector, label: String, onClick: () -> Unit) {
    Surface(onClick = onClick, color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(14.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(Primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, Modifier.size(18.dp), tint = Secondary)
            }
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = OnBackground)
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp), tint = OnSurfaceVariant)
        }
    }
}
