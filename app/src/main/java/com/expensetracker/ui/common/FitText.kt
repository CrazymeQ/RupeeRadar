package com.expensetracker.ui.common

import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle

/**
 * One line that shrinks until it fits. For headline amounts, which must never
 * be cut off. Nothing is drawn until the size has settled, so it doesn't jump.
 */
@Composable
fun FitText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    var scale by remember(text, style) { mutableFloatStateOf(1f) }
    var fits by remember(text, style) { mutableStateOf(false) }
    Text(
        text = text,
        color = color,
        style = if (scale == 1f) style else style.copy(fontSize = style.fontSize * scale, letterSpacing = style.letterSpacing * scale),
        maxLines = 1,
        softWrap = false,
        modifier = modifier.drawWithContent { if (fits) drawContent() },
        onTextLayout = { if (it.didOverflowWidth && scale > 0.4f) scale *= 0.92f else fits = true },
    )
}
