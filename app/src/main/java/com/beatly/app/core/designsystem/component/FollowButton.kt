package com.beatly.app.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.OnBackground
import com.beatly.app.core.designsystem.OnSurfaceVariant

/** Spotify-style follow pill: solid white "Seguir", outlined "Siguiendo" once followed. */
@Composable
fun FollowButton(
    following: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(Dimens.RadiusPill)
    val base = modifier
        .clip(shape)
        .clickable(onClick = onToggle)
    val styled = if (following) {
        base.border(1.dp, OnSurfaceVariant, shape)
    } else {
        base.background(Color.White)
    }
    Box(modifier = styled.padding(horizontal = Dimens.SpaceLg, vertical = Dimens.SpaceSm)) {
        Text(
            text = if (following) "Siguiendo" else "Seguir",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (following) OnBackground else Color.Black,
        )
    }
}
