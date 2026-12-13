package com.vabxsen.caden.ui.settings

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.vabxsen.caden.BuildConfig
import com.vabxsen.caden.R
import com.vabxsen.caden.ui.components.CadenScreen
import com.vabxsen.caden.ui.components.EmptyLine
import com.vabxsen.caden.ui.components.ScreenHeader
import com.vabxsen.caden.ui.components.SectionLabel
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenTheme

/** Phase 1 placeholder with the app version. Viewer settings and licences arrive in Phases 5–6. */
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val colors = CadenTheme.colors
    CadenScreen(clearNav = false) {
        ScreenHeader(title = stringResource(R.string.action_settings), onBack = onBack)
        Spacer(Modifier.height(CadenDimens.SectionGap))
        EmptyLine(stringResource(R.string.settings_coming))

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
            Spacer(Modifier.width(12.dp))
            Text(
                text = BuildConfig.VERSION_NAME,
                style = CadenTheme.type.metadata,
                color = colors.textSecondary,
            )
        }
    }
}
