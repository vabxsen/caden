package com.vabxsen.caden.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/** Corner radii from the design system. */
object CadenShapes {
    val Tile = RoundedCornerShape(CadenDimens.TileRadius)
    val Chip = RoundedCornerShape(12.dp)
    val IconButton = RoundedCornerShape(14.dp)
    val NavPill = RoundedCornerShape(32.dp)
    val NavItem = RoundedCornerShape(24.dp)
    val RowBar = RoundedCornerShape(5.dp)
    val Field = RoundedCornerShape(14.dp)
    val Pill = RoundedCornerShape(percent = 50)
    val Menu = RoundedCornerShape(14.dp)
    val Dialog = RoundedCornerShape(CadenDimens.TileRadius)
    /** PDF thumbnails: square-ish corners so the page edge still reads as paper. */
    val Thumbnail = RoundedCornerShape(4.dp)
}

internal val CadenMaterialShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = CadenShapes.Chip,
    medium = CadenShapes.IconButton,
    large = CadenShapes.Tile,
    extraLarge = CadenShapes.NavPill,
)
