package com.expensetracker.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Mid-tone colours that keep white initials readable in light and dark themes. */
private val AvatarPalette = listOf(
    Color(0xFF5B6CD6), Color(0xFF2E8B7A), Color(0xFFC0563B), Color(0xFF8E5BC9), Color(0xFF3B82B8),
    Color(0xFFB8486E), Color(0xFF5E8D3A), Color(0xFFB07A1E), Color(0xFF4F6B85), Color(0xFF8A5A44),
)

/**
 * Coloured initials for a merchant (colour from the merchantKey hash), with
 * the category icon as a small badge. Decorative: the row's text says it all.
 */
@Composable
fun MerchantAvatar(
    name: String?,
    key: String?,
    categoryIcon: ImageVector?,
    categoryColor: Color?,
    size: Dp = 40.dp,
    modifier: Modifier = Modifier,
) {
    val bg = AvatarPalette[AvatarMath.colorIndex(key ?: name, AvatarPalette.size)]
    Box(modifier.size(size)) {
        Box(Modifier.size(size).background(bg, CircleShape), contentAlignment = Alignment.Center) {
            Text(AvatarMath.initials(name), color = Color.White, fontWeight = FontWeight.SemiBold,
                fontSize = (size.value * 0.36f).sp, maxLines = 1)
        }
        if (categoryIcon != null) {
            val badge = size * 0.45f
            Box(
                Modifier.align(Alignment.BottomEnd).offset(x = 3.dp, y = 3.dp).size(badge)
                    .background(MaterialTheme.colorScheme.surface, CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.surface, CircleShape)
                    .padding(1.5.dp)
                    .background((categoryColor ?: MaterialTheme.colorScheme.primary).copy(alpha = 0.18f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(categoryIcon, null, tint = categoryColor ?: MaterialTheme.colorScheme.primary, modifier = Modifier.size(badge * 0.62f))
            }
        }
    }
}
