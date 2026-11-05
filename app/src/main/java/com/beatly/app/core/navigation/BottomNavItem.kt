package com.beatly.app.core.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.ui.graphics.vector.ImageVector
import com.beatly.app.R

/**
 * Bottom navigation entries. [CREATE] is special: it is not a destination, it opens the
 * "create" flow (new playlist) instead of navigating, so it is never shown as selected.
 */
enum class BottomNavItem(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    HOME(
        route = BeatlyDestinations.HOME,
        labelRes = R.string.nav_home,
        selectedIcon = Icons.Filled.Home,
        unselectedIcon = Icons.Outlined.Home,
    ),
    SEARCH(
        route = BeatlyDestinations.SEARCH,
        labelRes = R.string.nav_search,
        selectedIcon = Icons.Filled.Search,
        unselectedIcon = Icons.Outlined.Search,
    ),
    LIBRARY(
        route = BeatlyDestinations.LIBRARY,
        labelRes = R.string.nav_library,
        selectedIcon = Icons.Filled.LibraryMusic,
        unselectedIcon = Icons.Outlined.LibraryMusic,
    ),
    CREATE(
        route = BeatlyDestinations.CREATE,
        labelRes = R.string.nav_create,
        selectedIcon = Icons.Filled.Add,
        unselectedIcon = Icons.Filled.Add,
    ),
}
