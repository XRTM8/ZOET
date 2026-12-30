package com.otium.zoet.ui.theme

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Neutral Obsidian palette (R == G == B on neutrals — zero blue/purple cast on VA/LCD TVs).
val ZoetVideoBackground = Color(0xFF000000)
val ZoetBackground = Color(0xFF050505)
val ZoetRailSurface = Color(0xFF0B0B0B)
val ZoetSurface = Color(0xFF0B0B0B)
val ZoetSurfaceRaised = Color(0xFF131313)
val ZoetSurfaceVariant = Color(0xFF1B1B1B)
val ZoetSurfaceSelected = Color(0xFF222222)
val ZoetBorder = Color(0xFF262626)
val ZoetBorderStrong = Color(0xFF2E2E2E)
val ZoetHairline = Color(0x14FFFFFF)
val ZoetHairlineStrong = Color(0x1FFFFFFF)

val ZoetPrimary = Color(0xFFF2F2F0)
val ZoetOnPrimary = Color(0xFF050505)
val ZoetTextPrimary = Color(0xFFF2F2F0)
val ZoetTextSecondary = Color(0xFF9A9A9A)
val ZoetTextTertiary = Color(0xFF6E6E6E)
val ZoetScrim = Color(0xCC000000)
val ZoetRatingStar = Color(0xFF5FA69B)
val ZoetAccentMist = Color(0xFFA8BFB8)
val ZoetError = Color(0xFFF05B52)

private val ZoetColorScheme = darkColorScheme(
    primary = ZoetPrimary,
    onPrimary = ZoetOnPrimary,
    secondary = ZoetPrimary,
    onSecondary = ZoetOnPrimary,
    secondaryContainer = ZoetSurfaceVariant,
    onSecondaryContainer = ZoetPrimary,
    background = ZoetBackground,
    onBackground = ZoetTextPrimary,
    surface = ZoetSurface,
    onSurface = ZoetTextPrimary,
    surfaceVariant = ZoetSurfaceVariant,
    onSurfaceVariant = ZoetTextSecondary,
    outline = ZoetBorder,
    outlineVariant = ZoetHairline,
    error = ZoetError,
    onError = Color.White
)

// Tuned 10-foot Android TV typography hierarchy.
// IMPORTANT: Never hardcode `color = ...` on Typography styles so Material3 LocalContentColor
// works properly on buttons, chips, and surfaces (avoids white-on-white text).
val ZoetTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 26.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.4).sp
    ),
    titleLarge = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp
    ),
    titleMedium = TextStyle(
        fontSize = 18.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.1).sp
    ),
    titleSmall = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold
    ),
    bodyLarge = TextStyle(
        fontSize = 16.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Normal
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium
    ),
    bodySmall = TextStyle(
        fontSize = 13.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.15.sp
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.2.sp
    )
)

object ZoetMotion {
    fun capsuleSpringFloat() = spring<Float>(
        dampingRatio = 0.80f,
        stiffness = 420f
    )

    fun railCapsuleSpringFloat() = spring<Float>(
        dampingRatio = 0.82f,
        stiffness = 380f
    )

    fun focusSpringFloat() = spring<Float>(
        dampingRatio = 0.85f,
        stiffness = 560f
    )

    fun colorTween(durationMs: Int = 130) = tween<Color>(
        durationMillis = durationMs,
        easing = FastOutSlowInEasing
    )

    val capsuleEnter: EnterTransition =
        fadeIn(tween(180)) +
            slideInVertically(spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMedium)) { it / 2 } +
            scaleIn(initialScale = 0.94f, animationSpec = tween(180))

    val capsuleExit: ExitTransition =
        fadeOut(tween(140)) +
            slideOutVertically(tween(140)) { it / 3 } +
            scaleOut(targetScale = 0.96f, animationSpec = tween(140))

    val osdTopEnter: EnterTransition =
        fadeIn(tween(180)) + slideInVertically(tween(200)) { -it / 3 }

    val osdTopExit: ExitTransition =
        fadeOut(tween(150)) + slideOutVertically(tween(160)) { -it / 3 }

    val osdBottomEnter: EnterTransition =
        fadeIn(tween(180)) + slideInVertically(tween(200)) { it / 3 }

    val osdBottomExit: ExitTransition =
        fadeOut(tween(150)) + slideOutVertically(tween(160)) { it / 3 }
}

@Composable
fun ZoetTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ZoetColorScheme,
        typography = ZoetTypography,
        content = content
    )
}
