package com.vabxsen.caden.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.text.format.Formatter
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.withResumed
import com.vabxsen.caden.BuildConfig
import com.vabxsen.caden.R
import com.vabxsen.caden.data.update.UpdateFailure
import com.vabxsen.caden.data.update.UpdateRepository
import com.vabxsen.caden.data.update.UpdateState
import com.vabxsen.caden.ui.components.DialogButton
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenMotion
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** Caden's newest release on GitHub, for when updating inside Caden doesn't work. */
private const val RELEASES_URL = "https://github.com/vabxsen/caden/releases/latest"

@HiltViewModel
class UpdateViewModel @Inject constructor(val updates: UpdateRepository) : ViewModel()

/**
 * "Check for updates" as a sheet: checking, downloading with progress, then Android's installer. Closing the sheet
 * stops it. Nothing shows until [UpdateRepository.start] is called.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateSheet(viewModel: UpdateViewModel = hiltViewModel()) {
    val updates = viewModel.updates
    val state by updates.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    fun open(intent: Intent?) {
        try {
            intent?.let(context::startActivity)
        } catch (_: ActivityNotFoundException) {
            updates.onInstallerMissing()
        }
    }

    LifecycleResumeEffect(updates) {
        updates.onReturn()
        onPauseOrDispose { }
    }
    // The installer opens by itself once the download is checked, or when the user comes back to Caden.
    val startNow = (state as? UpdateState.Ready)?.startNow == true
    LaunchedEffect(startNow) {
        if (startNow) lifecycle.withResumed { open(updates.install()) }
    }

    if (state == UpdateState.Idle) return
    val colors = CadenTheme.colors
    ModalBottomSheet(
        onDismissRequest = updates::cancel,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surface,
        contentColor = colors.textPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = colors.borderDashed) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = CadenDimens.ScreenHorizontal)
                .padding(bottom = CadenDimens.SheetBottomPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            UpdateBadge(state)
            Spacer(Modifier.height(CadenDimens.SectionGap))
            Text(
                text = titleOf(state),
                style = CadenTheme.type.sectionTitle,
                color = colors.textPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Spacer(Modifier.height(CadenDimens.LabelGap))
            Text(
                text = detailOf(state),
                style = CadenTheme.type.body,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(CadenDimens.SectionGap))
            when (state) {
                is UpdateState.Ready -> InkButton(stringResource(R.string.update_install)) { open(updates.install()) }
                is UpdateState.NeedsPermission ->
                    InkButton(stringResource(R.string.update_open_settings)) { open(updates.permissionIntent()) }
                is UpdateState.Failed -> {
                    InkButton(stringResource(R.string.update_try_again), updates::start)
                    Spacer(Modifier.height(CadenDimens.LabelGap))
                    DialogButton(stringResource(R.string.update_open_github), colors.textPrimary, enabled = true) {
                        open(Intent(Intent.ACTION_VIEW, RELEASES_URL.toUri()).addCategory(Intent.CATEGORY_BROWSABLE))
                    }
                }
                UpdateState.UpToDate -> InkButton(stringResource(R.string.update_done), updates::cancel)
                else -> DialogButton(
                    text = stringResource(R.string.action_cancel),
                    color = colors.textSecondary,
                    enabled = true,
                    onClick = updates::cancel,
                )
            }
        }
    }
}

@Composable
private fun titleOf(state: UpdateState): String = when (state) {
    UpdateState.Idle, UpdateState.Checking -> stringResource(R.string.update_checking)
    UpdateState.UpToDate -> stringResource(R.string.update_up_to_date)
    is UpdateState.Downloading -> stringResource(R.string.update_downloading, state.version)
    is UpdateState.Ready, is UpdateState.NeedsPermission -> stringResource(
        R.string.update_ready,
        (state as? UpdateState.Ready)?.version ?: (state as UpdateState.NeedsPermission).version,
    )
    is UpdateState.Installing -> stringResource(R.string.update_installing, state.version)
    is UpdateState.Failed -> stringResource(R.string.update_failed)
}

@Composable
private fun detailOf(state: UpdateState): String {
    val context = LocalContext.current
    return when (state) {
        UpdateState.Idle, UpdateState.Checking -> stringResource(R.string.update_checking_detail)
        UpdateState.UpToDate -> stringResource(R.string.update_up_to_date_detail, BuildConfig.VERSION_NAME)
        is UpdateState.Downloading -> stringResource(
            R.string.update_progress,
            (state.doneBytes * 100 / state.totalBytes).toInt(),
            Formatter.formatShortFileSize(context, state.doneBytes),
            Formatter.formatShortFileSize(context, state.totalBytes),
        )
        is UpdateState.Ready -> stringResource(R.string.update_ready_detail)
        is UpdateState.NeedsPermission -> stringResource(R.string.update_permission_detail)
        is UpdateState.Installing -> stringResource(R.string.update_installing_detail)
        is UpdateState.Failed -> stringResource(
            when (state.reason) {
                UpdateFailure.OFFLINE -> R.string.update_failed_offline
                UpdateFailure.GITHUB -> R.string.update_failed_github
                UpdateFailure.BAD_FILE -> R.string.update_failed_file
                UpdateFailure.STORAGE -> R.string.update_failed_storage
                UpdateFailure.INSTALLER -> R.string.update_failed_installer
            },
        )
    }
}

/**
 * Caden's icon in a ring. The ring turns while checking and installing and fills up with the download; the cat
 * breathes while there is work going on. The text under it says the same, so screen readers skip this.
 */
@Composable
private fun UpdateBadge(state: UpdateState) {
    val colors = CadenTheme.colors
    val turning = state is UpdateState.Checking || state is UpdateState.Installing
    val working = turning || state is UpdateState.Downloading
    val target = when (state) {
        is UpdateState.Downloading -> state.doneBytes.toFloat() / state.totalBytes
        UpdateState.UpToDate, is UpdateState.Ready, is UpdateState.NeedsPermission -> 1f
        else -> 0f
    }
    val progress by animateFloatAsState(
        targetValue = target,
        animationSpec = tween(CadenMotion.SLOW_MS, easing = CadenMotion.StandardEasing),
        label = "update progress",
    )
    Box(
        modifier = Modifier
            .size(CadenDimens.UpdateRing)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        if (turning) {
            CircularProgressIndicator(
                modifier = Modifier.fillMaxSize(),
                color = colors.accent,
                trackColor = colors.border,
                strokeWidth = CadenDimens.UpdateRingStroke,
            )
        } else {
            CircularProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxSize(),
                color = colors.accent,
                trackColor = colors.border,
                strokeWidth = CadenDimens.UpdateRingStroke,
            )
        }
        Crossfade(
            targetState = state == UpdateState.UpToDate,
            animationSpec = tween(CadenMotion.SLOW_MS, easing = CadenMotion.StandardEasing),
            label = "update icon",
        ) { upToDate ->
            if (upToDate) {
                Box(Modifier.size(CadenDimens.UpdateIcon), contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_check),
                        contentDescription = null,
                        modifier = Modifier.size(CadenDimens.MessageIcon),
                        tint = colors.accent,
                    )
                }
            } else {
                CatIcon(breathing = working)
            }
        }
    }
}

/** The app icon as launchers show it: the middle 72 of its 108 units, on yellow. */
@Composable
private fun CatIcon(breathing: Boolean) {
    val scale = if (breathing) {
        val transition = rememberInfiniteTransition(label = "update cat")
        transition.animateFloat(
            initialValue = 1f,
            targetValue = CadenMotion.BREATHE_SCALE,
            animationSpec = infiniteRepeatable(
                tween(CadenMotion.BREATHE_MS, easing = CadenMotion.StandardEasing),
                RepeatMode.Reverse,
            ),
            label = "update cat scale",
        )
    } else {
        null
    }
    Box(
        modifier = Modifier
            .size(CadenDimens.UpdateIcon)
            .graphicsLayer {
                scaleX = scale?.value ?: 1f
                scaleY = scaleX
            }
            .clip(CircleShape)
            .background(CadenTheme.colors.highlightYellow),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.requiredSize(CadenDimens.UpdateIcon * 1.5f),
            tint = Color.Unspecified,
        )
    }
}

/** The sheet's main button: full width, in ink. */
@Composable
private fun InkButton(text: String, onClick: () -> Unit) {
    val colors = CadenTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = CadenDimens.PanelButtonHeight)
            .clip(CadenShapes.IconButton)
            .background(colors.textPrimary)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = CadenDimens.InkButtonPadding, vertical = CadenDimens.LabelGap),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, style = CadenTheme.type.button, color = colors.background, textAlign = TextAlign.Center)
    }
}
