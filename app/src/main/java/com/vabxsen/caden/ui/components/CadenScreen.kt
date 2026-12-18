package com.vabxsen.caden.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenTheme

/**
 * Standard scrolling screen: `background` colour, 20 dp side padding, 24 dp below the status bar.
 * When [clearNav] is true the content ends with room for the floating nav.
 */
@Composable
fun CadenScreen(
    modifier: Modifier = Modifier,
    clearNav: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(CadenTheme.colors.background)
            // Outside the scroll, so scrolled content is clipped below the status bar and the bar keeps the
            // background colour.
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .padding(horizontal = CadenDimens.ScreenHorizontal)
            .padding(top = CadenDimens.ScreenTop),
    ) {
        content()
        if (clearNav) Spacer(Modifier.height(CadenDimens.NavClearance))
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
    }
}

/**
 * [CadenScreen] for long lists: the same padding, but a `LazyColumn`, so only rows on screen are composed.
 * [header] scrolls with the list.
 */
@Composable
fun CadenListScreen(
    modifier: Modifier = Modifier,
    clearNav: Boolean = true,
    state: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit,
) {
    val navBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        state = state,
        modifier = modifier
            .fillMaxSize()
            .background(CadenTheme.colors.background)
            .statusBarsPadding()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        contentPadding = PaddingValues(
            start = CadenDimens.ScreenHorizontal,
            end = CadenDimens.ScreenHorizontal,
            top = CadenDimens.ScreenTop,
            bottom = if (clearNav) navBar + CadenDimens.NavClearance else navBar,
        ),
        content = content,
    )
}
