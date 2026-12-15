package com.vabxsen.caden.ui.settings

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.vabxsen.caden.R
import com.vabxsen.caden.ui.components.CadenScreen
import com.vabxsen.caden.ui.components.ScreenHeader
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenMotion
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** A bundled component and its licence file in `assets/licenses/`. */
private class Bundled(val name: String, val licence: String, val file: String)

/** Everything inside the APK that comes with its own licence: the viewer's JS libraries, fonts and icons. */
private val BundledComponents = listOf(
    Bundled("docx-preview 0.4.1", "Apache-2.0", "docx-preview_LICENSE.txt"),
    Bundled("JSZip 3.10.2", "MIT", "jszip_LICENSE.txt"),
    Bundled("SheetJS Community Edition 0.20.3", "Apache-2.0", "sheetjs_LICENSE.txt"),
    Bundled("pptx-renderer 1.4.0", "Apache-2.0", "pptx-renderer_LICENSE.txt"),
    Bundled("Apache ECharts 6.1.0", "Apache-2.0", "echarts_LICENSE.txt"),
    Bundled("ZRender 6.1.0", "BSD-3-Clause", "zrender_LICENSE.txt"),
    Bundled("tslib 2.3.0", "0BSD", "tslib_LICENSE.txt"),
    Bundled("epub.js 0.3.93", "BSD-2-Clause", "epubjs_LICENSE.txt"),
    Bundled("epub.js helpers (lodash, marks-pane, path-webpack, event-emitter, d, es5-ext, type)", "MIT and ISC", "epubjs-helpers_LICENSES.txt"),
    Bundled("Space Grotesk", "SIL Open Font License 1.1", "space_grotesk_OFL.txt"),
    Bundled("Inter", "SIL Open Font License 1.1", "inter_OFL.txt"),
    Bundled("Lucide icons", "ISC", "lucide_LICENSE.txt"),
)

/** Settings, About: open-source licences. Tap a component to read its licence. */
@Composable
fun LicencesScreen(onBack: () -> Unit) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    CadenScreen(clearNav = false) {
        ScreenHeader(title = stringResource(R.string.settings_licences), onBack = onBack)
        Spacer(Modifier.height(CadenDimens.SectionGap))
        BundledComponents.forEach { component ->
            LicenceItem(
                component = component,
                expanded = open == component.file,
                onToggle = { open = if (open == component.file) null else component.file },
            )
        }
    }
}

@Composable
private fun LicenceItem(component: Bundled, expanded: Boolean, onToggle: () -> Unit) {
    val colors = CadenTheme.colors
    val state = stringResource(if (expanded) R.string.licence_expanded else R.string.licence_collapsed)
    Column(Modifier.animateContentSize(tween(CadenMotion.STANDARD_MS, easing = CadenMotion.StandardEasing))) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = CadenDimens.RowHeight)
                .clickable(role = Role.Button, onClick = onToggle)
                .semantics { stateDescription = state },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(text = component.name, style = CadenTheme.type.fileName, color = colors.textPrimary)
                Text(text = component.licence, style = CadenTheme.type.metadata, color = colors.textSecondary)
            }
            Spacer(Modifier.width(CadenDimens.LabelGap))
            Icon(
                painter = painterResource(if (expanded) R.drawable.ic_chevron_up else R.drawable.ic_chevron_down),
                contentDescription = null,
                modifier = Modifier.size(CadenDimens.IconButtonIcon),
                tint = colors.textSecondary,
            )
        }
        if (expanded) {
            LicenceText(component.file)
            Spacer(Modifier.height(CadenDimens.LabelGap))
        }
    }
}

@Composable
private fun LicenceText(file: String) {
    val colors = CadenTheme.colors
    val context = LocalContext.current
    val text by produceState<String?>(null, file) {
        value = withContext(Dispatchers.IO) {
            try {
                context.assets.open("licenses/$file").bufferedReader().use { it.readText() }
            } catch (_: IOException) {
                ""
            }
        }
    }
    text?.let {
        Text(
            text = it.trim(),
            style = CadenTheme.type.documentMono,
            color = colors.textSecondary,
            modifier = Modifier
                .fillMaxWidth()
                .clip(CadenShapes.IconButton)
                .background(colors.surface)
                .padding(CadenDimens.LicenceTextPadding),
        )
    }
}
