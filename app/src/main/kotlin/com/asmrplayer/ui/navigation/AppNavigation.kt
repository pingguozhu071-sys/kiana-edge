package com.asmrplayer.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.asmrplayer.ui.components.AsmrBottomBar
import com.asmrplayer.ui.components.MiniPlayer
import com.asmrplayer.ui.screens.library.LibraryScreen
import com.asmrplayer.ui.screens.player.PlayerScreen
import com.asmrplayer.ui.screens.playlists.PlaylistsScreen
import com.asmrplayer.ui.screens.search.SearchScreen
import com.asmrplayer.ui.screens.settings.SettingsScreen
import com.asmrplayer.ui.screens.video.VideoPlayerScreen

sealed class Screen(val route: String) {
    data object Library : Screen("library")
    data object Search : Screen("search")
    data object Playlists : Screen("playlists")
    data object Settings : Screen("settings")
    data object Player : Screen("player")
    data object VideoPlayer : Screen("video_player/{mediaId}") {
        fun createRoute(mediaId: String) = "video_player/$mediaId"
    }
    data object PlaylistDetail : Screen("playlist_detail/{playlistId}") {
        fun createRoute(playlistId: String) = "playlist_detail/$playlistId"
    }
}

@Composable
fun AsmrPlayerApp() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    val showBottomBar = currentDestination?.route in listOf(
        Screen.Library.route,
        Screen.Search.route,
        Screen.Playlists.route,
        Screen.Settings.route
    )

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                AsmrBottomBar(
                    currentRoute = currentDestination?.route,
                    onNavigate = { route ->
                        navController.navigate(route) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Screen.Library.route,
            modifier = Modifier.padding(innerPadding),
            enterTransition = { fadeIn(tween(300)) + slideInHorizontally(tween(300)) { it / 4 } },
            exitTransition = { fadeOut(tween(200)) },
            popEnterTransition = { fadeIn(tween(300)) },
            popExitTransition = { fadeOut(tween(200)) + slideOutHorizontally(tween(200)) { it / 4 } }
        ) {
            composable(Screen.Library.route) {
                LibraryScreen(
                    onMediaClick = { mediaId ->
                        navController.navigate(Screen.Player.route)
                    },
                    onVideoClick = { mediaId ->
                        navController.navigate(Screen.VideoPlayer.createRoute(mediaId))
                    }
                )
            }

            composable(Screen.Search.route) {
                SearchScreen(
                    onMediaClick = { navController.navigate(Screen.Player.route) }
                )
            }

            composable(Screen.Playlists.route) {
                PlaylistsScreen(
                    onPlaylistClick = { playlistId ->
                        navController.navigate(Screen.PlaylistDetail.createRoute(playlistId))
                    }
                )
            }

            composable(Screen.Settings.route) {
                SettingsScreen()
            }

            composable(Screen.Player.route) {
                PlayerScreen(
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            composable(
                route = Screen.VideoPlayer.route,
                arguments = listOf(navArgument("mediaId") { type = NavType.StringType })
            ) { backStackEntry ->
                val mediaId = backStackEntry.arguments?.getString("mediaId") ?: return@composable
                VideoPlayerScreen(
                    mediaId = mediaId,
                    onNavigateBack = { navController.popBackStack() }
                )
            }
        }
    }
}
