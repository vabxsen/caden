package com.vabxsen.caden.ui.library

import android.content.ActivityNotFoundException
import android.content.Context
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.vabxsen.caden.R
import com.vabxsen.caden.data.files.StorageAccess
import com.vabxsen.caden.ui.components.CadenInkButton
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme

/**
 * Asks to see the phone's files, in the lists that show them all once it's allowed. On Android 11+ the button opens
 * the system's "All files access" switch, and the list notices when the user comes back; before that, Android asks
 * in a box and [onAnswered] is called.
 */
@Composable
fun PhoneAccessPrompt(onAnswered: () -> Unit, onMessage: (String) -> Unit, modifier: Modifier = Modifier) {
    val colors = CadenTheme.colors
    val context = LocalContext.current
    val activity = LocalActivity.current
    val noSettings = stringResource(R.string.phone_access_no_settings)
    val openSettings = { if (!openAccessSettings(context)) onMessage(noSettings) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // After "Don't ask again" Android answers no without showing its box: only the settings can change that.
        if (!granted && activity?.shouldShowRequestPermissionRationale(StorageAccess.LEGACY_PERMISSION) == false) {
            openSettings()
        }
        onAnswered()
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(CadenShapes.Tile)
            .background(colors.surface)
            .padding(CadenDimens.PanelVerticalPadding),
    ) {
        Text(
            text = stringResource(R.string.phone_access_title),
            style = CadenTheme.type.sectionTitle,
            color = colors.textPrimary,
        )
        Spacer(Modifier.height(CadenDimens.LabelGap))
        Text(
            text = stringResource(R.string.phone_access_body),
            style = CadenTheme.type.body,
            color = colors.textSecondary,
        )
        Spacer(Modifier.height(CadenDimens.PanelGap))
        CadenInkButton(
            text = stringResource(R.string.phone_access_allow),
            onClick = {
                if (StorageAccess.usesSettings) openSettings() else permission.launch(StorageAccess.LEGACY_PERMISSION)
            },
        )
    }
}

/** Opens the first settings screen this phone has. False if it has none of them. */
private fun openAccessSettings(context: Context): Boolean = StorageAccess.settingsIntents(context).any { intent ->
    try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
