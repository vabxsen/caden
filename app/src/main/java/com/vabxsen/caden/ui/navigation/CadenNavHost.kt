package com.vabxsen.caden.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.vabxsen.caden.R
import com.vabxsen.caden.data.files.FileKind
import com.vabxsen.caden.ui.browse.BrowseScreen
import com.vabxsen.caden.ui.browse.FolderScreen
import com.vabxsen.caden.ui.browse.TypeListScreen
import com.vabxsen.caden.ui.components.CadenSnackbarHost
import com.vabxsen.caden.ui.components.FloatingNavBar
import com.vabxsen.caden.ui.components.TopTab
import com.vabxsen.caden.ui.components.rememberDocumentPicker
import com.vabxsen.caden.ui.components.showReplacing
import com.vabxsen.caden.ui.home.HomeScreen
import com.vabxsen.caden.ui.library.LibraryFileUi
import com.vabxsen.caden.ui.search.SearchScreen
import com.vabxsen.caden.ui.settings.LicencesScreen
import com.vabxsen.caden.ui.settings.SettingsScreen
import com.vabxsen.caden.ui.starred.StarredScreen
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenMotion
import com.vabxsen.caden.ui.theme.CadenTheme
import com.vabxsen.caden.viewer.ViewerIntents

/**
 * App shell: the nav graph, the floating nav pill (Home, Browse, Starred and type lists) and
 * a snackbar host. Search and Settings open on top and hide the pill. Files open in `ViewerActivity`.
 */
@Composable
fun CadenNavHost(modifier: Modifier = Modifier) {
    val colors = CadenTheme.colors
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination

    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val pickerMissingMessage = stringResource(R.string.picker_missing)
    val showMessage: (String) -> Unit = { message -> snackbarHostState.showReplacing(scope, message) }
    // Library files open in the viewer, which also moves them to the top of Recents.
    val openLibraryFile: (LibraryFileUi) -> Unit = { file -> ViewerIntents.open(context, file.uri.toUri()) }
    // A picked file opens in the viewer, which keeps access to it for Recents.
    val picker = rememberDocumentPicker(
        onPicked = { uri -> ViewerIntents.open(context, uri) },
        onUnavailable = { snackbarHostState.showReplacing(scope, pickerMissingMessage) },
    )

    val showNav = destination == null || destination.showsNav()
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // 24 dp above the bottom edge, but never on top of the system navigation bar.
    val navBottom = maxOf(CadenDimens.NavBottomOffset, navInset + 8.dp)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        NavHost(
            navController = navController,
            startDestination = HomeRoute,
            modifier = Modifier.fillMaxSize(),
            enterTransition = { ScreenEnter },
            exitTransition = { ScreenExit },
            popEnterTransition = { ScreenPopEnter },
            popExitTransition = { ScreenPopExit },
        ) {
            composable<HomeRoute> { entry ->
                HomeScreen(
                    onOpenKind = { kind ->
                        entry.ifResumed { navController.navigate(TypeListRoute(kind.name)) }
                    },
                    onOpenFile = { picker.open(FileKind.allMimeTypes) },
                    onOpenSource = { source -> picker.open(FileKind.allMimeTypes, source.initialUri()) },
                    onOpenRecent = openLibraryFile,
                    onSearch = { entry.ifResumed { navController.navigate(SearchRoute) } },
                    onSettings = { entry.ifResumed { navController.navigate(SettingsRoute) } },
                    onMessage = showMessage,
                )
            }
            composable<BrowseRoute> { entry ->
                BrowseScreen(
                    onOpenFolder = { folder ->
                        entry.ifResumed { navController.navigate(FolderRoute(folder.treeUri, folder.displayName)) }
                    },
                    onMessage = showMessage,
                )
            }
            composable<FolderRoute> { entry ->
                val route = entry.toRoute<FolderRoute>()
                FolderScreen(
                    onBack = { entry.ifResumed { navController.popBackStack() } },
                    onOpenFolder = { child ->
                        entry.ifResumed { navController.navigate(FolderRoute(route.treeUri, child.name, child.documentId)) }
                    },
                    onOpen = openLibraryFile,
                    onMessage = showMessage,
                )
            }
            composable<StarredRoute> { StarredScreen(onOpen = openLibraryFile, onMessage = showMessage) }
            composable<TypeListRoute> { entry ->
                TypeListScreen(
                    onBack = { entry.ifResumed { navController.popBackStack() } },
                    onFindMore = { kind -> picker.open(kind.members.flatMap { it.mimeTypes }) },
                    onOpen = openLibraryFile,
                    onMessage = showMessage,
                )
            }
            composable<SearchRoute> { entry ->
                SearchScreen(
                    onBack = { entry.ifResumed { navController.popBackStack() } },
                    onOpen = openLibraryFile,
                    onMessage = showMessage,
                )
            }
            composable<SettingsRoute> { entry ->
                SettingsScreen(
                    onBack = { entry.ifResumed { navController.popBackStack() } },
                    onOpenLicences = { entry.ifResumed { navController.navigate(LicencesRoute) } },
                    onMessage = showMessage,
                )
            }
            composable<LicencesRoute> { entry ->
                LicencesScreen(onBack = { entry.ifResumed { navController.popBackStack() } })
            }
        }

        AnimatedVisibility(
            visible = showNav,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(tween(CadenMotion.STANDARD_MS, easing = CadenMotion.StandardEasing)) +
                slideInVertically(tween(CadenMotion.STANDARD_MS, easing = CadenMotion.StandardEasing)) { it / 2 },
            exit = fadeOut(tween(CadenMotion.FAST_MS, easing = CadenMotion.StandardEasing)) +
                slideOutVertically(tween(CadenMotion.FAST_MS, easing = CadenMotion.StandardEasing)) { it / 2 },
        ) {
            FloatingNavBar(
                selected = destination.selectedTab(),
                onSelect = { tab -> navController.navigateToTab(tab) },
                modifier = Modifier.padding(bottom = navBottom),
            )
        }

        CadenSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = CadenDimens.ScreenHorizontal)
                .padding(
                    bottom = if (showNav) {
                        navBottom + CadenDimens.NavHeight + 12.dp
                    } else {
                        navBottom
                    },
                ),
        )
    }
}

private fun NavDestination.showsNav(): Boolean =
    hasRoute<HomeRoute>() || hasRoute<BrowseRoute>() || hasRoute<FolderRoute>() || hasRoute<StarredRoute>() ||
        hasRoute<TypeListRoute>()

/** Type lists belong to Home and folders to Browse, so their tab stays highlighted there. */
private fun NavDestination?.selectedTab(): TopTab = when {
    this == null -> TopTab.HOME
    hasRoute<BrowseRoute>() || hasRoute<FolderRoute>() -> TopTab.BROWSE
    hasRoute<StarredRoute>() -> TopTab.STARRED
    else -> TopTab.HOME
}

private fun NavController.navigateToTab(tab: TopTab) {
    when (tab) {
        // Home is the start destination: go back to its root rather than restoring a saved stack.
        TopTab.HOME -> if (!popBackStack(HomeRoute, inclusive = false)) navigate(HomeRoute)
        TopTab.BROWSE -> navigateTopLevel(BrowseRoute)
        TopTab.STARRED -> navigateTopLevel(StarredRoute)
    }
}

private fun <T : Any> NavController.navigateTopLevel(route: T) {
    navigate(route) {
        popUpTo(HomeRoute) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** Ignores taps that land while a screen is still animating in or out (no double navigation). */
private inline fun NavBackStackEntry.ifResumed(block: () -> Unit) {
    if (lifecycle.currentState == Lifecycle.State.RESUMED) block()
}

// Short fade + slide. Compose scales these by the system animator duration, so they are
// instant when the user turns animations off.
private val ScreenEnter: EnterTransition =
    fadeIn(tween(CadenMotion.STANDARD_MS, easing = CadenMotion.StandardEasing)) +
        slideInHorizontally(tween(CadenMotion.STANDARD_MS, easing = CadenMotion.StandardEasing)) { it / 12 }

private val ScreenExit: ExitTransition =
    fadeOut(tween(CadenMotion.FAST_MS, easing = CadenMotion.StandardEasing))

private val ScreenPopEnter: EnterTransition =
    fadeIn(tween(CadenMotion.STANDARD_MS, easing = CadenMotion.StandardEasing))

private val ScreenPopExit: ExitTransition =
    fadeOut(tween(CadenMotion.FAST_MS, easing = CadenMotion.StandardEasing)) +
        slideOutHorizontally(tween(CadenMotion.STANDARD_MS, easing = CadenMotion.StandardEasing)) { it / 12 }
