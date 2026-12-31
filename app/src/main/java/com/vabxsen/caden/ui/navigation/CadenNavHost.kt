package com.vabxsen.caden.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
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
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.vabxsen.caden.R
import com.vabxsen.caden.data.files.FileKind
import com.vabxsen.caden.ui.browse.FolderScreen
import com.vabxsen.caden.ui.browse.TypeListScreen
import com.vabxsen.caden.ui.components.CadenSnackbarHost
import com.vabxsen.caden.ui.components.openFileButtonBottom
import com.vabxsen.caden.ui.components.rememberDocumentPicker
import com.vabxsen.caden.ui.components.showReplacing
import com.vabxsen.caden.ui.home.HomeScreen
import com.vabxsen.caden.ui.library.LibraryFileUi
import com.vabxsen.caden.ui.make.MakePdfScreen
import com.vabxsen.caden.ui.search.SearchScreen
import com.vabxsen.caden.ui.settings.LicencesScreen
import com.vabxsen.caden.ui.settings.SettingsScreen
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenMotion
import com.vabxsen.caden.ui.theme.CadenTheme
import com.vabxsen.caden.viewer.ViewerIntents

/**
 * App shell: the nav graph and a snackbar host. Home holds the Recent / Starred / Folders tabs and the Open file
 * button; folders, type lists, Search and Settings open on top of it. Files open in `ViewerActivity`.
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
    val openLibraryFile: (LibraryFileUi) -> Unit = { file -> ViewerIntents.open(context, file.uri.toUri(), kind = file.kind) }
    // A picked file opens in the viewer, which keeps access to it for Recents.
    val picker = rememberDocumentPicker(
        onPicked = { uri -> ViewerIntents.open(context, uri) },
        onUnavailable = { snackbarHostState.showReplacing(scope, pickerMissingMessage) },
    )

    val onHome = destination == null || destination.hasRoute<HomeRoute>()
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val fabBottom = openFileButtonBottom()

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
                    onOpenFile = { source -> picker.open(FileKind.allMimeTypes, source?.initialUri()) },
                    onMakePdf = { camera -> entry.ifResumed { navController.navigate(MakePdfRoute(camera)) } },
                    onOpen = openLibraryFile,
                    onOpenFolder = { folder ->
                        entry.ifResumed { navController.navigate(FolderRoute(folder.treeUri, folder.displayName)) }
                    },
                    onSearch = { entry.ifResumed { navController.navigate(SearchRoute) } },
                    onSettings = { entry.ifResumed { navController.navigate(SettingsRoute) } },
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
            composable<MakePdfRoute> {
                MakePdfScreen(
                    // Not only while resumed: the picker or camera may just be closing.
                    onClose = { navController.popBackStack<MakePdfRoute>(inclusive = true) },
                    onSaved = { uri ->
                        navController.popBackStack<MakePdfRoute>(inclusive = true)
                        ViewerIntents.open(context, uri, kind = FileKind.PDF)
                    },
                )
            }
            composable<LicencesRoute> { entry ->
                LicencesScreen(onBack = { entry.ifResumed { navController.popBackStack() } })
            }
        }

        CadenSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = CadenDimens.ScreenHorizontal)
                .padding(
                    bottom = if (onHome) {
                        fabBottom + CadenDimens.FabHeight + CadenDimens.SnackbarGap
                    } else {
                        navInset + CadenDimens.FabNavBarGap
                    },
                ),
        )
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
