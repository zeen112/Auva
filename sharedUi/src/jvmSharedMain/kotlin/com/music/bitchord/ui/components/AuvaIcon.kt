package com.music.bitchord.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The three icon sizes anything in the app may draw a glyph at.
 *
 * Before this the sizes were literals scattered through every screen — 14, 15,
 * 16, 17, 18, 19, 20, 22, 24dp and worse, sometimes three of them in one file —
 * so two icons that were meant to match didn't. A glyph is one of these three,
 * chosen by where it sits rather than by feel:
 *
 *  - [Small]: a mark inside something else — a chip, a badge, a disc.
 *  - [Medium]: a row's leading icon, a menu glyph, a list entry.
 *  - [Large]: a navigation tab, a toolbar action.
 *
 * Hero transport glyphs (the play button and its neighbours) are deliberately
 * larger than [Large] and keep their own sizes: they are the thing being
 * pressed, not a mark beside something else.
 */
object AuvaIconSize {
    val Small: Dp = 18.dp
    val Medium: Dp = 20.dp
    val Large: Dp = 24.dp
}

/**
 * An icon glyph centred in a fixed-size box.
 *
 * An [Icon] on its own already draws at the size it is given, so the box looks
 * redundant — until a glyph's viewport isn't square, or a caller pads the icon
 * and the glyph drifts off centre. The box is the slot the layout reserves and
 * the glyph is centred in it, so rows of icons line up even when the glyphs
 * themselves don't share a shape.
 */
@Composable
fun AuvaIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    size: Dp = AuvaIconSize.Medium,
) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(size),
        )
    }
}

/** The same fixed slot for a [Painter] glyph. */
@Composable
fun AuvaIcon(
    painter: Painter,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    size: Dp = AuvaIconSize.Medium,
) {
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Icon(
            painter = painter,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(size),
        )
    }
}
