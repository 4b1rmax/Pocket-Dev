package com.pocket.dev.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Pocket Dev design v2 tokens.
 *
 * Identity: the app's own violet (#8B5CF6) + cyan (#22D3EE) palette, kept from
 * v1, combined with the *feel* of a modern glassy IDE shell (soft elevation,
 * generous radii, calm spacing) — but with original values, not copied tokens.
 */

/** Spacing scale (4dp grid) used by every screen instead of ad-hoc dp values. */
object PocketSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val screen = 20.dp
}

/** Corner radii: cards are soft, sheets/hero surfaces are extra round. */
object PocketRadii {
    val chip = 12.dp
    val card = 20.dp
    val tile = 16.dp
    val sheet = 28.dp
    val pill = 999.dp
}

val PocketShapes = Shapes(
    small = RoundedCornerShape(PocketRadii.chip),
    medium = RoundedCornerShape(PocketRadii.card),
    large = RoundedCornerShape(PocketRadii.sheet),
    extraLarge = RoundedCornerShape(36.dp),
)

/**
 * Typography tuned for a coding tool: tight, confident headlines; readable
 * body text; letter-spaced uppercase labels; monospace reserved for code and
 * terminal output via [PocketMono].
 */
val PocketTypography = Typography(
    headlineMedium = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontSize = 23.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.4.sp),
    labelSmall = TextStyle(fontSize = 10.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.9.sp),
)

/** Monospace stack for code/terminal text. */
val PocketMono: FontFamily = FontFamily.Monospace

/** Primary identity gradient (violet → cyan), for hero borders and accents. */
@Composable
private fun pocketGradientBrush(alpha: Float = 1f): Brush {
    val scheme = MaterialTheme.colorScheme
    return Brush.linearGradient(
        colors = listOf(
            scheme.primary.copy(alpha = alpha),
            scheme.secondary.copy(alpha = alpha),
        ),
    )
}

/** Soft hairline gradient border used on glass surfaces. */
@Composable
fun pocketGlassBorderBrush(): Brush {
    val scheme = MaterialTheme.colorScheme
    return Brush.linearGradient(
        colors = listOf(
            scheme.primary.copy(alpha = 0.45f),
            scheme.outlineVariant,
            scheme.secondary.copy(alpha = 0.35f),
        ),
    )
}

/**
 * Glass surface: translucent theme surface over the app background, a soft
 * shadow and a subtle violet→cyan hairline border. Pair with [clip] content
 * (buttons/text) inside; shape defaults to a [PocketRadii.card] card.
 */
@Composable
fun Modifier.pocketGlass(
    shape: Shape = RoundedCornerShape(PocketRadii.card),
    elevation: Dp = 6.dp,
): Modifier {
    val scheme = MaterialTheme.colorScheme
    return this
        .shadow(elevation, shape, clip = false)
        .clip(shape)
        .background(scheme.surface.copy(alpha = 0.86f), shape)
        .border(1.dp, pocketGlassBorderBrush(), shape)
}
