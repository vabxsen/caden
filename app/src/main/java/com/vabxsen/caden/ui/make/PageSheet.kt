package com.vabxsen.caden.ui.make

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.vabxsen.caden.data.make.DraftPage
import com.vabxsen.caden.data.make.PageLayout
import com.vabxsen.caden.ui.theme.CadenDimens
import com.vabxsen.caden.ui.theme.CadenShapes
import com.vabxsen.caden.ui.theme.CadenTheme

/** Where a page's picture comes from: at once if it's in memory, else read in the background. */
class PagePreviews(
    val cached: (DraftPage, Int) -> Bitmap?,
    val load: suspend (DraftPage, Int) -> Bitmap?,
)

/** [page]'s picture, about [longest] pixels each way. After an edit the old picture stays until the new one is ready. */
@Composable
fun rememberPagePicture(page: DraftPage, previews: PagePreviews, longest: Int): ImageBitmap? {
    val now = remember(page, longest) { previews.cached(page, longest)?.asImageBitmap() }
    var last by remember(page.file) { mutableStateOf(now) }
    LaunchedEffect(page, longest) { last = now ?: previews.load(page, longest)?.asImageBitmap() ?: last }
    return now ?: last
}

/** [page] as it will come out: white A4 paper, upright or sideways, with the picture in the middle. */
@Composable
fun PageSheet(page: DraftPage, picture: ImageBitmap?, modifier: Modifier = Modifier) {
    val layout = remember(page) { PageLayout.of(page.size) }
    val ratio = layout.pageWidth.toFloat() / layout.pageHeight
    Box(
        modifier = modifier
            .aspectRatio(ratio, matchHeightConstraintsFirst = ratio < 1f)
            .shadow(CadenDimens.CardElevation, CadenShapes.Thumbnail)
            .clip(CadenShapes.Thumbnail)
            .background(CadenTheme.colors.paper),
        contentAlignment = Alignment.Center,
    ) {
        if (picture != null) {
            Image(bitmap = picture, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
    }
}
