package com.planecatcher.ui.nav

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.planecatcher.ui.collection.CollectionScreen
import com.planecatcher.ui.collection.PlaneDetailScreen
import com.planecatcher.ui.home.CameraScreen
import com.planecatcher.ui.home.MapScreen
import com.planecatcher.ui.onboarding.OnboardingScreen
import com.planecatcher.ui.onboarding.OnboardingViewModel
import com.planecatcher.ui.onboarding.TutorialCatch
import com.planecatcher.ui.profile.ProfileScreen
import com.planecatcher.ui.quiz.QuizScreen

private object Routes {
    const val ONBOARDING = "onboarding"
    const val COLLECTION = "collection"
    const val CAMERA = "radar"
    const val MAP = "map"
    const val PROFILE = "profile"
    const val TUTORIAL = "tutorial"
    const val QUIZ = "quiz/{hex}"
    const val DETAIL = "detail/{hex}"
    fun quiz(hex: String) = "quiz/$hex"
    fun detail(hex: String) = "detail/$hex"
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

/** R31: bottom tab bar of the Radar Night look. The radar is home; the camera is a button on it. */
private val tabs = listOf(
    Tab(Routes.CAMERA, "Radar", Icons.Filled.Radar),
    Tab(Routes.MAP, "Map", Icons.Filled.Map),
    Tab(Routes.COLLECTION, "Hangar", Icons.Filled.GridView),
    Tab(Routes.PROFILE, "Me", Icons.Filled.Person),
)

@Composable
fun AppNav(
    onboardingDone: Boolean,
    onOnboardingFinished: () -> Unit,
    requestedHex: String?,
    onRequestHandled: () -> Unit,
) {
    val nav = rememberNavController()
    // Fixed on first composition so finishing onboarding doesn't rebuild the graph.
    val startDestination = remember { if (onboardingDone) Routes.CAMERA else Routes.ONBOARDING }
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val onTab = tabs.any { it.route == route }

    // A notification tap opens the Camera tab, which shows that plane.
    LaunchedEffect(requestedHex) {
        if (requestedHex != null && onboardingDone && route != Routes.CAMERA && route != Routes.MAP) nav.switchTab(Routes.CAMERA)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (onTab) {
                Column {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    BottomTabs(selected = route, onSelect = { nav.switchTab(it) })
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            NavHost(navController = nav, startDestination = startDestination, modifier = Modifier.fillMaxSize()) {
                composable(Routes.ONBOARDING) {
                    OnboardingScreen(onFinished = {
                        onOnboardingFinished()
                        nav.navigate(Routes.CAMERA) { popUpTo(Routes.ONBOARDING) { inclusive = true } }
                    })
                }
                composable(Routes.COLLECTION) {
                    CollectionScreen(onOpen = { hex -> nav.navigate(Routes.detail(hex)) })
                }
                composable(Routes.CAMERA) {
                    CameraScreen(
                        requestedHex = requestedHex,
                        onRequestHandled = onRequestHandled,
                        onStartCatch = { hex -> nav.navigate(Routes.quiz(hex)) },
                    )
                }
                composable(Routes.MAP) {
                    MapScreen(
                        requestedHex = requestedHex,
                        onRequestHandled = onRequestHandled,
                        onStartCatch = { hex -> nav.navigate(Routes.quiz(hex)) },
                    )
                }
                composable(Routes.PROFILE) {
                    ProfileScreen(onReplayTutorial = { nav.navigate(Routes.TUTORIAL) })
                }
                composable(Routes.TUTORIAL) {
                    val vm: OnboardingViewModel = hiltViewModel()
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) {
                        TutorialCatch(onPlay = vm::play, onDone = { nav.popBackStack() })
                    }
                }
                composable(Routes.QUIZ, arguments = listOf(navArgument("hex") { type = NavType.StringType })) {
                    QuizScreen(
                        onDone = { nav.popBackStack() },
                        onOpenCollection = { hex ->
                            nav.switchTab(Routes.COLLECTION)
                            nav.navigate(Routes.detail(hex))
                        },
                    )
                }
                composable(Routes.DETAIL, arguments = listOf(navArgument("hex") { type = NavType.StringType })) {
                    PlaneDetailScreen(onBack = { nav.popBackStack() })
                }
            }
        }
    }
}

@Composable
private fun BottomTabs(selected: String?, onSelect: (String) -> Unit) {
    val c = MaterialTheme.colorScheme
    NavigationBar(containerColor = c.surfaceContainerLow, tonalElevation = 0.dp) {
        tabs.forEach { tab ->
            NavigationBarItem(
                selected = tab.route == selected,
                onClick = { onSelect(tab.route) },
                icon = { Icon(tab.icon, contentDescription = null) },
                label = { Text(tab.label, style = MaterialTheme.typography.labelMedium) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = c.primary,
                    selectedTextColor = c.primary,
                    indicatorColor = c.primaryContainer,
                    unselectedIconColor = c.onSurfaceVariant,
                    unselectedTextColor = c.onSurfaceVariant,
                ),
            )
        }
    }
}

private fun NavHostController.switchTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
