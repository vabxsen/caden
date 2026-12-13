package com.vabxsen.caden.ui.starred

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

/** Phase 1 placeholder. Starred files arrive in Phase 3. */
@Composable
fun StarredScreen() {
    CadenScreen {
        ScreenHeader(title = stringResource(R.string.nav_starred))
        Spacer(Modifier.height(CadenDimens.SectionGap))
        EmptyLine(stringResource(R.string.starred_empty))
    }
}
