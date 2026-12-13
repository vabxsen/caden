package com.vabxsen.caden.ui.browse

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.vabxsen.caden.R
import com.vabxsen.caden.data.files.FileKind
import com.vabxsen.caden.ui.components.CadenButton
import com.vabxsen.caden.ui.components.CadenScreen
import com.vabxsen.caden.ui.components.EmptyLine
import com.vabxsen.caden.ui.components.ScreenHeader
import com.vabxsen.caden.ui.components.markerColor
import com.vabxsen.caden.ui.components.tileLabelRes
import com.vabxsen.caden.ui.components.typeListEmptyRes
import com.vabxsen.caden.ui.theme.CadenDimens

/**
 * Type list (PDFs / Word / Excel). Phase 1 shows the empty state and "Find more";
 * the file list and sort menu arrive in Phase 3.
 */
@Composable
fun TypeListScreen(
    kind: FileKind,
    onBack: () -> Unit,
    onFindMore: () -> Unit,
) {
    CadenScreen {
        ScreenHeader(
            title = stringResource(kind.tileLabelRes),
            onBack = onBack,
            dotColor = kind.markerColor(),
        )
        Spacer(Modifier.height(CadenDimens.SectionGap))
        EmptyLine(stringResource(kind.typeListEmptyRes))
        Spacer(Modifier.height(CadenDimens.SectionGap))
        CadenButton(
            text = stringResource(R.string.type_list_find_more),
            icon = R.drawable.ic_search,
            onClick = onFindMore,
        )
    }
}
