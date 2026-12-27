package com.sharkord.android.ui.navigation

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.sharkord.android.ui.home.HomeScreen
import com.sharkord.android.ui.login.LoginScreen
import com.sharkord.android.ui.settings.UserSettingsScreen

@Composable
fun AppNavigation(
    modifier: Modifier = Modifier,
    voiceViewModel: com.sharkord.android.ui.voice.VoiceViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
) {
    val navController = rememberNavController()
    val transitionSpec = tween<androidx.compose.ui.unit.IntOffset>(260, easing = FastOutSlowInEasing)
    val fadeSpec = tween<Float>(220, easing = FastOutSlowInEasing)

    NavHost(
        navController = navController,
        startDestination = "login",
        modifier = modifier,
        enterTransition = {
            slideInHorizontally(animationSpec = transitionSpec) { it / 5 } + fadeIn(animationSpec = fadeSpec)
        },
        exitTransition = {
            slideOutHorizontally(animationSpec = transitionSpec) { -it / 10 } + fadeOut(animationSpec = fadeSpec)
        },
        popEnterTransition = {
            slideInHorizontally(animationSpec = transitionSpec) { -it / 10 } + fadeIn(animationSpec = fadeSpec)
        },
        popExitTransition = {
            slideOutHorizontally(animationSpec = transitionSpec) { it / 5 } + fadeOut(animationSpec = fadeSpec)
        }
    ) {
        composable("login") {
            LoginScreen(
                onLoginSuccess = {
                    navController.navigate("home") {
                        popUpTo("login") { inclusive = true }
                    }
                }
            )
        }
        composable("home") {
            HomeScreen(
                onLogout = {
                    navController.navigate("login") {
                        popUpTo("home") { inclusive = true }
                    }
                },
                onNavigateToSettings = {
                    navController.navigate("user_settings")
                },
                onNavigateToServerSettings = {
                    navController.navigate("server_settings")
                },
                onNavigateToChannelSettings = { channelId ->
                    navController.navigate("channel_settings/$channelId")
                },
                voiceViewModel = voiceViewModel
            )
        }
        composable("user_settings") {
            UserSettingsScreen(
                onBackClick = {
                    navController.popBackStack()
                },
                onAccountDeleted = {
                    navController.navigate("login") {
                        popUpTo(0) { inclusive = true }
                    }
                }
            )
        }
        composable("server_settings") {
            com.sharkord.android.ui.settings.ServerSettingsScreen(
                onBackClick = {
                    navController.popBackStack()
                }
            )
        }
        composable(
            route = "channel_settings/{channelId}",
            arguments = listOf(androidx.navigation.navArgument("channelId") { type = androidx.navigation.NavType.IntType })
        ) { backStackEntry ->
            val channelId = backStackEntry.arguments?.getInt("channelId") ?: return@composable
            com.sharkord.android.ui.settings.ChannelSettingsScreen(
                channelId = channelId,
                onBackClick = {
                    navController.popBackStack()
                }
            )
        }
    }
}
