package com.vabxsen.caden.ui.browse

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.vabxsen.caden.R
import com.vabxsen.caden.ui.components.CadenScreen
import com.vabxsen.caden.ui.components.EmptyLine
import com.vabxsen.caden.ui.components.ScreenHeader
import com.vabxsen.caden.ui.theme.CadenDimens

/** Phase 1 placeholder. Granted folders ("Add folder") arrive in Phase 5. */
@Composable
fun BrowseScreen() {
    CadenScreen {
        ScreenHeader(title = stringResource(R.string.nav_browse))
        Spacer(Modifier.height(CadenDimens.SectionGap))
        EmptyLine(stringResource(R.string.browse_empty))
    }
}
