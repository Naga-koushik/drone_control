package com.dronecontrol.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Destinations. Bottom-bar tabs are in [tabs]; Connection is opened from Home.
 */
sealed class Screen(val route: String, val title: String, val icon: ImageVector) {
    object Home : Screen("home", "Home", Icons.Outlined.Home)
    object Map : Screen("map", "Map", Icons.Outlined.Explore)
    object Telemetry : Screen("telemetry", "Telemetry", Icons.Outlined.Insights)
    object Settings : Screen("settings", "Settings", Icons.Outlined.Settings)
    object Connection : Screen("connection", "Connection", Icons.Outlined.Settings)

    companion object {
        val tabs = listOf(Home, Map, Telemetry, Settings)
    }
}
