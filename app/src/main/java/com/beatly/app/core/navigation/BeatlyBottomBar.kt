package com.beatly.app.core.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.beatly.app.core.designsystem.Primary
import com.beatly.app.core.designsystem.Secondary
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import com.beatly.app.core.designsystem.BarBackground
import com.beatly.app.core.designsystem.Dimens
import com.beatly.app.core.designsystem.OnSurfaceVariant

@Composable
fun BeatlyBottomBar(
    navController: NavHostController,
    onCreateClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route?.substringBefore('?')

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(BarBackground)
            // Keeps the labels clear of the system gesture bar.
            .navigationBarsPadding()
            .height(Dimens.BottomBarHeight),
    ) {
        BottomNavItem.entries.forEach { item ->
            val isCreate = item == BottomNavItem.CREATE
            val selected = !isCreate && (
                currentRoute == item.route ||
                    currentRoute?.startsWith(item.route) == true
                )
            val color = if (selected) Primary else if (isCreate) Secondary else OnSurfaceVariant

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .selectable(selected = selected, role = Role.Tab) {
                        when {
                            isCreate -> onCreateClick()
                            currentRoute != item.route -> navController.navigate(item.route) {
                                popUpTo(BeatlyDestinations.HOME) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    Modifier.size(width = 50.dp, height = 30.dp)
                        .background(color.copy(alpha = if (selected || isCreate) 0.16f else 0f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                        contentDescription = null,
                        tint = color,
                        modifier = Modifier.size(Dimens.IconMd),
                    )
                }
                Text(
                    text = stringResource(item.labelRes),
                    fontSize = 11.sp,
                    color = color,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}
