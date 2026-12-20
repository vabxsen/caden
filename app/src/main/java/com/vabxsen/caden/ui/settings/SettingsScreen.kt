package com.vabxsen.caden.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.vabxsen.caden.BuildConfig
import com.vabxsen.caden.R
import com.vabxsen.caden.data.defaults.DefaultApp
import com.vabxsen.caden.data.files.FileKind
import com.vabxsen.caden.data.settings.PdfPageMode
import com.vabxsen.caden.data.settings.PdfScrollDirection
import com.vabxsen.caden.data.settings.ReaderSettings
import com.vabxsen.caden.data.settings.ThemeMode
import com.vabxsen.caden.ui.components.CadenButton
import com.vabxsen.caden.ui.components.CadenDialog
import com.vabxsen.caden.ui.components.CadenSwitch
import com.vabxsen.caden.ui.components.Choice
import com.vabxsen.caden.ui.components.ChoicePills
import com.vabxsen.caden.ui.components.CadenScreen
import com.vabxsen.caden.ui.components.ScreenHeader
import com.vabxsen.caden.ui.components.SectionLabel
import com.vabxsen.caden.ui.components.markerColor
import com.vabxsen.caden.ui.library.SheetAction
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenTheme
import com.vabxsen.caden.viewer.typeNameRes

/** Caden's newest release on GitHub; GitHub shows the list of releases while there is none. */
private const val RELEASES_URL = "https://github.com/vabxsen/caden/releases/latest"

/** Settings: which app opens each file type, reading settings, Clear recents, and About. */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenLicences: () -> Unit,
    onMessage: (String) -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val clearedMessage = stringResource(R.string.settings_recents_cleared)
    val signatureDeletedMessage = stringResource(R.string.settings_signature_deleted)
    val currentOnMessage by rememberUpdatedState(onMessage)
    LaunchedEffect(viewModel) {
        viewModel.notices.collect { notice ->
            when (notice) {
                SettingsNotice.RECENTS_CLEARED -> currentOnMessage(clearedMessage)
                SettingsNotice.SIGNATURE_DELETED -> currentOnMessage(signatureDeletedMessage)
            }
        }
    }

    // Check again whenever Settings comes back, above all after Android's "Open with" box.
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose { }
    }
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.launches.collect { intent ->
                try {
                    context.startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                    viewModel.onLaunchFailed()
                }
            }
        }
    }

    val colors = CadenTheme.colors
    CadenScreen {
        ScreenHeader(title = stringResource(R.string.action_settings), onBack = onBack)
        Spacer(Modifier.height(CadenDimens.SectionGap))
        DefaultViewerSection(
            rows = state.defaults,
            onRow = viewModel::fix,
            onMakeDefault = viewModel::makeCadenDefault,
        )

        state.reader?.let { reader ->
            Spacer(Modifier.height(CadenDimens.SectionGap))
            SectionLabel(stringResource(R.string.settings_appearance))
            Spacer(Modifier.height(CadenDimens.LabelGap))
            SettingTitle(stringResource(R.string.settings_theme))
            Spacer(Modifier.height(CadenDimens.LabelGap))
            ChoicePills(
                choices = listOf(
                    Choice(ThemeMode.SYSTEM, stringResource(R.string.settings_theme_system)),
                    Choice(ThemeMode.DARK, stringResource(R.string.settings_theme_dark)),
                    Choice(ThemeMode.LIGHT, stringResource(R.string.settings_theme_light)),
                ),
                selected = reader.theme,
                onSelect = viewModel::setTheme,
            )

            Spacer(Modifier.height(CadenDimens.SectionGap))
            ReadingSection(
                reader = reader,
                onPdfMode = viewModel::setDefaultPdfMode,
                onScrollDirection = viewModel::setPdfScrollDirection,
                onKeepScreenOn = viewModel::setKeepScreenOn,
            )
        }

        Spacer(Modifier.height(CadenDimens.SectionGap))
        SectionLabel(stringResource(R.string.settings_library))
        Spacer(Modifier.height(CadenDimens.LabelGap))
        CadenButton(
            text = stringResource(R.string.settings_clear_recents),
            icon = R.drawable.ic_x,
            onClick = viewModel::askClearRecents,
        )
        if (state.hasSignature) {
            Spacer(Modifier.height(CadenDimens.LabelGap))
            CadenButton(
                text = stringResource(R.string.settings_delete_signature),
                icon = R.drawable.ic_trash,
                onClick = viewModel::askDeleteSignature,
            )
        }

        Spacer(Modifier.height(CadenDimens.SectionGap))
        SectionLabel(stringResource(R.string.settings_about))
        Spacer(Modifier.height(CadenDimens.LabelGap))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = CadenDimens.MinTouchTarget),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.settings_version),
                style = CadenTheme.type.fileName,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(CadenDimens.LabelGap))
            Text(
                text = BuildConfig.VERSION_NAME,
                style = CadenTheme.type.metadata,
                color = colors.textSecondary,
            )
        }
        val noBrowserMessage = stringResource(R.string.pdf_link_no_app)
        AboutLinkRow(
            title = stringResource(R.string.settings_check_updates),
            detail = stringResource(R.string.settings_check_updates_detail),
            icon = R.drawable.ic_open_external,
            onClick = {
                // The browser checks, not Caden: Caden has no internet access (see "Check for updates" in NOTES.md).
                val intent = Intent(Intent.ACTION_VIEW, RELEASES_URL.toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
                try {
                    context.startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                    onMessage(noBrowserMessage)
                }
            },
        )
        AboutLinkRow(
            title = stringResource(R.string.settings_licences),
            icon = R.drawable.ic_chevron_right,
            onClick = onOpenLicences,
        )
    }

    if (state.confirmClearRecents) {
        CadenDialog(
            title = stringResource(R.string.settings_clear_recents_title),
            confirmLabel = stringResource(R.string.settings_clear_recents_confirm),
            dismissLabel = stringResource(R.string.action_cancel),
            onConfirm = viewModel::clearRecents,
            onDismiss = viewModel::dismissClearRecents,
        ) {
            Text(
                text = stringResource(R.string.settings_clear_recents_body),
                style = CadenTheme.type.body,
                color = colors.textSecondary,
            )
        }
    }

    if (state.confirmDeleteSignature) {
        CadenDialog(
            title = stringResource(R.string.settings_delete_signature_title),
            confirmLabel = stringResource(R.string.settings_delete_signature_confirm),
            dismissLabel = stringResource(R.string.action_cancel),
            onConfirm = viewModel::deleteSignature,
            onDismiss = viewModel::dismissDeleteSignature,
        ) {
            Text(
                text = stringResource(R.string.settings_delete_signature_body),
                style = CadenTheme.type.body,
                color = colors.textSecondary,
            )
        }
    }

    when (val sheet = state.sheet) {
        is DefaultViewerSheet.HeldByOtherApp -> HelpSheet(
            kind = sheet.kind,
            body = stringResource(R.string.default_other_body, sheet.app.label),
            action = stringResource(R.string.default_open_app_settings, sheet.app.label),
            onAction = { viewModel.openOtherAppSettings(sheet) },
            onDismiss = viewModel::dismissSheet,
        )
        is DefaultViewerSheet.Stuck -> HelpSheet(
            kind = sheet.kind,
            body = sheet.appName?.let { stringResource(R.string.default_stuck_body, it) }
                ?: stringResource(R.string.default_stuck_body_unknown),
            action = stringResource(R.string.default_try_again),
            onAction = { viewModel.tryAgain(sheet) },
            onDismiss = viewModel::dismissSheet,
        )
        null -> Unit
    }
}

/** Default PDF page mode, PDF scroll direction and Keep screen on. */
@Composable
private fun ReadingSection(
    reader: ReaderSettings,
    onPdfMode: (PdfPageMode) -> Unit,
    onScrollDirection: (PdfScrollDirection) -> Unit,
    onKeepScreenOn: (Boolean) -> Unit,
) {
    val colors = CadenTheme.colors
    SectionLabel(stringResource(R.string.settings_reading))
    Spacer(Modifier.height(CadenDimens.LabelGap))
    SettingTitle(stringResource(R.string.settings_pdf_mode))
    Spacer(Modifier.height(CadenDimens.LabelGap))
    ChoicePills(
        choices = listOf(
            Choice(PdfPageMode.NORMAL, stringResource(R.string.settings_pdf_mode_normal)),
            Choice(PdfPageMode.DARK_PAGE, stringResource(R.string.settings_pdf_mode_dark)),
        ),
        selected = reader.defaultPdfMode,
        onSelect = onPdfMode,
    )
    Spacer(Modifier.height(CadenDimens.SectionGap))
    SettingTitle(stringResource(R.string.settings_scroll_direction))
    Spacer(Modifier.height(CadenDimens.LabelGap))
    ChoicePills(
        choices = listOf(
            Choice(PdfScrollDirection.VERTICAL, stringResource(R.string.settings_scroll_vertical)),
            Choice(PdfScrollDirection.HORIZONTAL, stringResource(R.string.settings_scroll_horizontal)),
        ),
        selected = reader.pdfScrollDirection,
        onSelect = onScrollDirection,
    )
    Spacer(Modifier.height(CadenDimens.LabelGap))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = CadenDimens.MinTouchTarget)
            .toggleable(value = reader.keepScreenOn, role = Role.Switch, onValueChange = onKeepScreenOn),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.settings_keep_screen_on),
            style = CadenTheme.type.fileName,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(CadenDimens.LabelGap))
        // The whole row toggles, so the switch itself is not a separate touch target.
        CadenSwitch(checked = reader.keepScreenOn, onCheckedChange = null)
    }
}

@Composable
private fun SettingTitle(text: String) {
    Text(text = text, style = CadenTheme.type.fileName, color = CadenTheme.colors.textPrimary)
}

/** One row per file type with the app that opens it, and the button that walks through the rest. */
@Composable
private fun DefaultViewerSection(
    rows: List<DefaultViewerRow>,
    onRow: (FileKind) -> Unit,
    onMakeDefault: () -> Unit,
) {
    val colors = CadenTheme.colors
    SectionLabel(stringResource(R.string.settings_default_viewer))
    Spacer(Modifier.height(CadenDimens.LabelGap))
    // The first check takes a moment; the rows appear when it is done.
    if (rows.isEmpty()) return
    rows.forEach { row -> DefaultViewerRowItem(row = row, onClick = { onRow(row.kind) }) }
    Spacer(Modifier.height(CadenDimens.LabelGap))
    if (rows.all { it.app == DefaultApp.Caden }) {
        Text(
            text = stringResource(R.string.default_all_set),
            style = CadenTheme.type.metadata,
            color = colors.textSecondary,
        )
    } else {
        CadenButton(text = stringResource(R.string.default_make), onClick = onMakeDefault)
        Spacer(Modifier.height(CadenDimens.LabelGap))
        Text(
            text = stringResource(R.string.default_help),
            style = CadenTheme.type.metadata,
            color = colors.textSecondary,
        )
    }
}

@Composable
private fun DefaultViewerRowItem(row: DefaultViewerRow, onClick: () -> Unit) {
    val colors = CadenTheme.colors
    val isCaden = row.app == DefaultApp.Caden
    val status = when (val app = row.app) {
        DefaultApp.Caden -> stringResource(R.string.app_name)
        DefaultApp.AskEveryTime -> stringResource(R.string.default_status_ask)
        is DefaultApp.OtherApp -> app.label
    }
    val actionLabel = stringResource(R.string.default_make)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = CadenDimens.MinTouchTarget)
            .then(
                if (isCaden) {
                    Modifier
                } else {
                    Modifier.clickable(onClickLabel = actionLabel, role = Role.Button, onClick = onClick)
                },
            )
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(CadenDimens.TypeDot)
                .background(row.kind.markerColor(), CircleShape),
        )
        Spacer(Modifier.width(CadenDimens.RowBarToText))
        Text(
            text = stringResource(row.kind.defaultLabelRes),
            style = CadenTheme.type.fileName,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(CadenDimens.LabelGap))
        Text(
            text = status,
            style = CadenTheme.type.metadata,
            color = if (isCaden) colors.textPrimary else colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Why Caden cannot simply become the default for [kind], what to do, and a button for the next step. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HelpSheet(kind: FileKind, body: String, action: String, onAction: () -> Unit, onDismiss: () -> Unit) {
    val colors = CadenTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        contentColor = colors.textPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = colors.borderDashed) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = CadenDimens.SheetBottomPadding),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = CadenDimens.ScreenHorizontal),
                verticalArrangement = Arrangement.spacedBy(CadenDimens.LabelGap),
            ) {
                Text(
                    text = stringResource(kind.defaultLabelRes),
                    style = CadenTheme.type.fileName,
                    color = colors.textPrimary,
                )
                Text(
                    text = body,
                    style = CadenTheme.type.body,
                    color = colors.textSecondary,
                )
            }
            Spacer(Modifier.height(CadenDimens.LabelGap))
            SheetAction(icon = R.drawable.ic_open_external, label = action, onClick = onAction)
        }
    }
}

@get:StringRes
private val FileKind.defaultLabelRes: Int
    get() = when (this) {
        FileKind.PDF -> R.string.default_kind_pdf
        FileKind.DOCX -> R.string.default_kind_docx
        FileKind.XLSX -> R.string.default_kind_xlsx
        FileKind.CSV -> R.string.default_kind_csv
        FileKind.TXT -> R.string.default_kind_txt
        // Not offered (see FileKind.defaultViewerKinds).
        FileKind.DOC, FileKind.XLS, FileKind.PPTX, FileKind.EPUB -> typeNameRes
    }

/** A row in About that goes somewhere: [title], an optional [detail] line under it, and [icon] at the end. */
@Composable
private fun AboutLinkRow(title: String, @DrawableRes icon: Int, onClick: () -> Unit, detail: String? = null) {
    val colors = CadenTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = CadenDimens.MinTouchTarget)
            .clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = CadenTheme.type.fileName, color = colors.textPrimary)
            if (detail != null) {
                Text(text = detail, style = CadenTheme.type.metadata, color = colors.textSecondary)
            }
        }
        Spacer(Modifier.width(CadenDimens.LabelGap))
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            modifier = Modifier.size(CadenDimens.IconButtonIcon),
            tint = colors.textSecondary,
        )
    }
}
