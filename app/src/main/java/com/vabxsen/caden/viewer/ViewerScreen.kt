package com.vabxsen.caden.viewer

import android.content.ContentResolver
import android.text.format.Formatter
import androidx.activity.compose.LocalActivity
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vabxsen.caden.R
import com.vabxsen.caden.data.files.OpenedFile
import com.vabxsen.caden.ui.components.CadenButton
import com.vabxsen.caden.ui.components.CadenSnackbarHost
import com.vabxsen.caden.ui.components.SectionLabel
import com.vabxsen.caden.ui.components.showReplacing
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenMotion
import com.vabxsen.caden.ui.theme.CadenTheme
import com.vabxsen.caden.viewer.pdf.PdfPages
import kotlinx.coroutines.delay

/** The viewer: top bar, the document (or a message), File info and snackbars. */
@Composable
fun ViewerScreen(viewModel: ViewerViewModel, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ViewerContentScreen(
        state = state,
        onBack = onBack,
        readingPosition = viewModel::readingPosition,
        onPageChanged = viewModel::onPageChanged,
        onPositionChanged = viewModel::onPositionChanged,
    )
}

@Composable
private fun ViewerContentScreen(
    state: ViewerUiState,
    onBack: () -> Unit,
    readingPosition: () -> ReadingPosition,
    onPageChanged: (Int) -> Unit,
    onPositionChanged: (ReadingPosition) -> Unit,
) {
    val colors = CadenTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var chromeVisible by rememberSaveable { mutableStateOf(true) }
    var showInfo by rememberSaveable { mutableStateOf(false) }

    val file = state.file
    val content = state.content
    // Tapping hides the bar only while reading a document; messages always keep it.
    val barVisible = chromeVisible || content !is ViewerContent.Pdf
    FullScreenEffect(fullScreen = !barVisible)

    val noOtherApp = stringResource(R.string.viewer_no_other_app)
    val cantShare = stringResource(R.string.viewer_cant_share)
    val shareLabel = stringResource(R.string.viewer_share)
    // Raw file:// paths can't be handed to other apps on modern Android.
    val canHandOff = file != null && file.uri.scheme == ContentResolver.SCHEME_CONTENT
    val openWithAnotherApp: () -> Unit = {
        if (file != null && !ViewerIntents.openWithAnotherApp(context, file.uri, file.shareMimeType)) {
            snackbarHostState.showReplacing(scope, noOtherApp)
        }
    }
    val menu = if (file != null && canHandOff) {
        listOf(
            ViewerAction(shareLabel, R.drawable.ic_share) {
                if (!ViewerIntents.share(context, file.uri, file.shareMimeType, shareLabel)) {
                    snackbarHostState.showReplacing(scope, cantShare)
                }
            },
            ViewerAction(stringResource(R.string.viewer_open_with), R.drawable.ic_open_external, openWithAnotherApp),
            ViewerAction(stringResource(R.string.viewer_file_info), R.drawable.ic_info) { showInfo = true },
        )
    } else {
        emptyList()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background),
    ) {
        when (content) {
            ViewerContent.Loading -> DelayedSpinner(Modifier.align(Alignment.Center))
            is ViewerContent.Pdf -> PdfPages(
                loader = content.loader,
                pageSizes = content.pageSizes,
                initialPosition = readingPosition,
                chromeVisible = barVisible,
                onTap = { chromeVisible = !chromeVisible },
                onPageChanged = onPageChanged,
                onPositionChanged = onPositionChanged,
            )
            is ViewerContent.NotYet -> ViewerMessage(
                icon = R.drawable.ic_info,
                text = stringResource(R.string.viewer_not_yet),
                onOpenWith = openWithAnotherApp.takeIf { canHandOff },
            )
            is ViewerContent.Failed -> ViewerMessage(
                icon = content.error.iconRes,
                text = stringResource(content.error.messageRes),
                onOpenWith = openWithAnotherApp.takeIf { canHandOff && content.error.offersOtherApp },
            )
        }

        AnimatedVisibility(
            visible = barVisible,
            modifier = Modifier.align(Alignment.TopCenter),
            enter = fadeIn(tween(CadenMotion.STANDARD_MS, easing = CadenMotion.StandardEasing)) +
                slideInVertically(tween(CadenMotion.STANDARD_MS, easing = CadenMotion.StandardEasing)) { -it / 2 },
            exit = fadeOut(tween(CadenMotion.FAST_MS, easing = CadenMotion.StandardEasing)) +
                slideOutVertically(tween(CadenMotion.FAST_MS, easing = CadenMotion.StandardEasing)) { -it / 2 },
        ) {
            ViewerTopBar(
                title = file?.displayName?.takeIf { it.isNotBlank() } ?: stringResource(R.string.viewer_untitled),
                onBack = onBack,
                menu = menu,
            )
        }

        CadenSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(viewerInsets().only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(horizontal = CadenDimens.ScreenHorizontal, vertical = CadenDimens.SectionGap),
        )
    }

    if (showInfo && file != null) {
        FileInfoSheet(
            file = file,
            pageCount = (content as? ViewerContent.Pdf)?.pageSizes?.size,
            onDismiss = { showInfo = false },
        )
    }
}

/** Hides the status and navigation bars while the top bar is hidden (full-screen reading). */
@Composable
private fun FullScreenEffect(fullScreen: Boolean) {
    val activity = LocalActivity.current ?: return
    val view = LocalView.current
    LaunchedEffect(fullScreen) {
        val controller = WindowCompat.getInsetsController(activity.window, view)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (fullScreen) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

/** A short centred message with an optional "Open with another app" button. Never a blank screen. */
@Composable
private fun ViewerMessage(
    @DrawableRes icon: Int,
    text: String,
    onOpenWith: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = CadenTheme.colors
    Box(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(viewerInsets())
            .padding(top = CadenDimens.ViewerBarHeight),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = CadenDimens.ScreenHorizontal, vertical = CadenDimens.SectionGap),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                modifier = Modifier.size(CadenDimens.MessageIcon),
                tint = colors.textSecondary,
            )
            Spacer(Modifier.height(CadenDimens.MessageGap))
            Text(
                text = text,
                style = CadenTheme.type.body,
                color = colors.textPrimary,
                textAlign = TextAlign.Center,
            )
            if (onOpenWith != null) {
                Spacer(Modifier.height(CadenDimens.SectionGap))
                CadenButton(
                    text = stringResource(R.string.viewer_open_with),
                    onClick = onOpenWith,
                    icon = R.drawable.ic_open_external,
                )
            }
        }
    }
}

/** A spinner that only appears if opening is slow (a cloud file downloading, say). */
@Composable
private fun DelayedSpinner(modifier: Modifier = Modifier) {
    val colors = CadenTheme.colors
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(CadenMotion.SPINNER_DELAY_MS)
        show = true
    }
    val description = stringResource(R.string.viewer_loading)
    if (show) {
        CircularProgressIndicator(
            modifier = modifier
                .size(CadenDimens.Spinner)
                .semantics { contentDescription = description },
            color = colors.accent,
            trackColor = colors.surface,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileInfoSheet(file: OpenedFile, pageCount: Int?, onDismiss: () -> Unit) {
    val colors = CadenTheme.colors
    val context = LocalContext.current
    val unknown = stringResource(R.string.info_unknown)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        contentColor = colors.textPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = colors.borderDashed) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CadenDimens.ScreenHorizontal)
                .padding(bottom = CadenDimens.SheetBottomPadding),
            verticalArrangement = Arrangement.spacedBy(CadenDimens.MessageGap),
        ) {
            SectionLabel(stringResource(R.string.viewer_file_info))
            InfoRow(R.string.info_name, file.displayName.ifBlank { unknown })
            InfoRow(
                R.string.info_type,
                file.kind?.let { stringResource(it.typeNameRes) } ?: file.mimeType ?: unknown,
            )
            InfoRow(R.string.info_size, file.sizeBytes?.let { Formatter.formatFileSize(context, it) } ?: unknown)
            if (pageCount != null) InfoRow(R.string.info_pages, pageCount.toString())
        }
    }
}

@Composable
private fun InfoRow(@StringRes label: Int, value: String) {
    val colors = CadenTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
    ) {
        Text(text = stringResource(label), style = CadenTheme.type.metadata, color = colors.textSecondary)
        Text(text = value, style = CadenTheme.type.body, color = colors.textPrimary)
    }
}
