package com.beatly.app.core.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.beatly.app.core.designsystem.Background
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.OnBackground
import com.beatly.app.core.designsystem.OnPrimary
import com.beatly.app.core.designsystem.OnSurfaceVariant
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.designsystem.SurfaceVariant
import com.beatly.app.core.designsystem.component.UserAvatar
import com.beatly.app.core.designsystem.component.userInitial

/** Turns "johan.carrion@gmail.com" into "Johan Carrion" for display. */
fun displayNameFromEmail(email: String?): String {
    val local = email?.substringBefore('@')?.trim().orEmpty()
    if (local.isBlank()) return "Usuario"
    return local
        .split('.', '_', '-', '+')
        .filter { it.isNotBlank() }
        .joinToString(" ") { part -> part.replaceFirstChar { it.uppercase() } }
        .takeIf { it.isNotBlank() } ?: "Usuario"
}

@Composable
fun ProfileDrawer(
    userName: String,
    onClose: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    photoUrl: String? = null,
    subtitle: String = "Ver perfil",
    onSync: (() -> Unit)? = null,
) {
    ModalDrawerSheet(
        modifier = modifier.fillMaxWidth(0.85f),
        drawerContainerColor = Background,
        drawerContentColor = OnBackground,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(vertical = Dimens.SpaceMd),
        ) {
            DrawerHeader(userName = userName, photoUrl = photoUrl, subtitle = subtitle)
            if (onSync != null) {
                DrawerOption(icon = Icons.Filled.Sync, label = "Sincronizar biblioteca", onClick = onSync)
            }
            Spacer(Modifier.size(Dimens.SpaceSm))

            DrawerOption(
                icon = Icons.Filled.WorkspacePremium,
                label = "Tu Premium",
                badge = "Individual",
                onClick = onClose,
            )
            DrawerOption(
                icon = Icons.Filled.BarChart,
                label = "Estadísticas de reproducción",
                onClick = onClose,
            )
            DrawerOption(
                icon = Icons.Filled.History,
                label = "Recientes",
                onClick = onClose,
            )
            DrawerOption(
                icon = Icons.Outlined.Notifications,
                label = "Tus avisos",
                onClick = onClose,
            )
            DrawerOption(
                icon = Icons.Outlined.Settings,
                label = "Configuración y privacidad",
                onClick = onOpenSettings,
            )

            Spacer(Modifier.size(Dimens.SpaceMd))
            SocialRow(onClose = onClose)
            Spacer(Modifier.size(Dimens.SpaceMd))
            MessagesSection(onClose = onClose)
            Spacer(Modifier.size(Dimens.SpaceXl))
        }
    }
}

@Composable
private fun DrawerHeader(userName: String, photoUrl: String?, subtitle: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UserAvatar(name = userName, photoUrl = photoUrl, size = 48.dp)
        Spacer(Modifier.width(Dimens.SpaceMd))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = userName,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = OnBackground,
                maxLines = 1,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = OnSurfaceVariant,
                maxLines = 2,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Primary),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = userInitial(userName),
                    color = OnPrimary,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            Spacer(Modifier.width(Dimens.SpaceXs))
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .border(1.dp, OnSurfaceVariant, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "Cambiar de perfil",
                    tint = OnBackground,
                    modifier = Modifier.size(Dimens.IconSm),
                )
            }
        }
    }
}

@Composable
private fun DrawerOption(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    badge: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceMd),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = OnBackground)
        Spacer(Modifier.width(Dimens.SpaceMd))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = OnBackground,
            modifier = Modifier.weight(1f),
        )
        if (badge != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(Dimens.RadiusPill))
                    .background(Primary)
                    .padding(horizontal = Dimens.SpaceSm, vertical = Dimens.SpaceXs),
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = OnPrimary,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun SocialRow(onClose: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Dimens.SpaceMd),
        horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceLg),
    ) {
        SocialShortcut(
            icon = Icons.Filled.Groups,
            title = "Actividad",
            subtitle = "Activar",
            onClick = onClose,
        )
        SocialShortcut(
            icon = Icons.Filled.PersonAdd,
            title = "Invitar a amigos",
            subtitle = null,
            onClick = onClose,
        )
    }
}

@Composable
private fun SocialShortcut(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier.widthIn(max = 120.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(SurfaceVariant)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = OnBackground)
        }
        Spacer(Modifier.size(Dimens.SpaceXs))
        Text(
            text = title,
            style = MaterialTheme.typography.bodySmall,
            color = OnBackground,
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = OnSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MessagesSection(onClose: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Dimens.SpaceMd),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Mensajes",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = OnBackground,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = OnSurfaceVariant,
            )
        }
        Spacer(Modifier.size(Dimens.SpaceXs))
        Text(
            text = "Comparte lo que te gusta con tus personas favoritas en Beatly.",
            style = MaterialTheme.typography.bodySmall,
            color = OnSurfaceVariant,
        )
        Spacer(Modifier.size(Dimens.SpaceMd))
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(Dimens.RadiusPill))
                .border(1.dp, OnSurfaceVariant, RoundedCornerShape(Dimens.RadiusPill))
                .clickable(onClick = onClose)
                .padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.Edit,
                contentDescription = null,
                tint = OnBackground,
                modifier = Modifier.size(Dimens.IconSm),
            )
            Spacer(Modifier.width(Dimens.SpaceSm))
            Text(
                text = "Nuevo mensaje",
                style = MaterialTheme.typography.bodyMedium,
                color = OnBackground,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}
