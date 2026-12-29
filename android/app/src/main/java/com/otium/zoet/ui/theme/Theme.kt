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

// True AMOLED cinema monochrome surface ladder — single disciplined white accent.
val ZoetBackground = Color(0xFF000000)
val ZoetRailSurface = Color(0xFF070709)
val ZoetSurface = Color(0xFF0D0D10)
val ZoetSurfaceRaised = Color(0xFF15151A)
val ZoetSurfaceVariant = Color(0xFF1A1A20)
val ZoetSurfaceSelected = Color(0xFF24242C)
val ZoetBorder = Color(0xFF22222A)
val ZoetBorderStrong = Color(0xFF343440)
val ZoetHairline = Color(0x14FFFFFF)

val ZoetPrimary = Color(0xFFFFFFFF)
val ZoetOnPrimary = Color(0xFF000000)
val ZoetTextPrimary = Color(0xFFF5F5F7)
val ZoetTextSecondary = Color(0xFF9C9CA6)
val ZoetTextTertiary = Color(0xFF70707A)
val ZoetScrim = Color(0xC2000000)
val ZoetRatingStar = Color(0xFFE5C158)
val ZoetError = Color(0xFFFF453A)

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

// Tuned 10-foot Android TV typography hierarchy for crisp legibility across a living room.
val ZoetTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 26.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.4).sp,
        color = ZoetTextPrimary
    ),
    titleLarge = TextStyle(
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp,
        color = ZoetTextPrimary
    ),
    titleMedium = TextStyle(
        fontSize = 18.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.1).sp,
        color = ZoetTextPrimary
    ),
    titleSmall = TextStyle(
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
        color = ZoetTextPrimary
    ),
    bodyLarge = TextStyle(
        fontSize = 16.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Normal,
        color = ZoetTextPrimary
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium,
        color = ZoetTextPrimary
    ),
    bodySmall = TextStyle(
        fontSize = 13.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
        color = ZoetTextSecondary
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
        dampingRatio = 0.78f,
        stiffness = 420f
    )

    fun railCapsuleSpringFloat() = spring<Float>(
        dampingRatio = 0.80f,
        stiffness = 380f
    )

    fun focusSpringFloat() = spring<Float>(
        dampingRatio = 0.84f,
        stiffness = 560f
    )

    fun colorTween(durationMs: Int = 140) = tween<Color>(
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
