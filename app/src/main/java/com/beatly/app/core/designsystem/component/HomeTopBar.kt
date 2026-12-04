package com.beatly.app.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.OnBackground
import com.beatly.app.core.designsystem.OnPrimary
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.designsystem.SurfaceVariant

/**
 * Single top row: the circular profile avatar (32dp, opens the drawer) pinned to the left edge,
 * immediately followed by the horizontally scrollable filter chips. There is no title/header and
 * no action on the right.
 */
@Composable
fun HomeTopRow(
    userName: String,
    onProfileClick: () -> Unit,
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    photoUrl: String? = null,
    showProfile: Boolean = true,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = Dimens.SpaceSm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showProfile) {
            Spacer(Modifier.width(Dimens.SpaceMd))
            UserAvatar(name = userName, photoUrl = photoUrl, onClick = onProfileClick)
            Spacer(Modifier.width(Dimens.SpaceSm))
        }

        LazyRow(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(end = Dimens.SpaceMd),
            horizontalArrangement = Arrangement.spacedBy(Dimens.SpaceSm),
        ) {
            items(options) { option ->
                val isSelected = option == selected
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(Dimens.RadiusPill))
                        .background(if (isSelected) Primary else SurfaceVariant)
                        .clickable { onSelect(option) }
                        .padding(horizontal = Dimens.SpaceMd, vertical = Dimens.SpaceSm),
                ) {
                    Text(
                        text = option,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isSelected) OnPrimary else OnBackground,
                    )
                }
            }
        }
    }
}
