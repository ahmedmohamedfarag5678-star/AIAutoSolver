package com.aiautosolver.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object SolverColors {
    val Background = Color(0xFF0A0E14)
    val Surface = Color(0xFF111827)
    val SurfaceElevated = Color(0xFF182235)
    val Border = Color(0xFF263348)
    val Primary = Color(0xFF38BDF8)      // Sky cyan
    val PrimaryDim = Color(0xFF0C4A6E)
    val Success = Color(0xFF22C55E)      // Emerald
    val SuccessDim = Color(0xFF052E16)
    val Warning = Color(0xFFF59E0B)      // Amber
    val WarningDim = Color(0xFF451A03)
    val Error = Color(0xFFEF4444)        // Red
    val ErrorDim = Color(0xFF450A0A)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)
}

private val DarkColors = darkColorScheme(
    primary = SolverColors.Primary,
    onPrimary = Color(0xFF042F46),
    primaryContainer = SolverColors.PrimaryDim,
    onPrimaryContainer = SolverColors.TextPrimary,
    secondary = SolverColors.Success,
    onSecondary = Color(0xFF052E16),
    background = SolverColors.Background,
    onBackground = SolverColors.TextPrimary,
    surface = SolverColors.Surface,
    onSurface = SolverColors.TextPrimary,
    surfaceVariant = SolverColors.SurfaceElevated,
    onSurfaceVariant = SolverColors.TextSecondary,
    outline = SolverColors.Border,
    error = SolverColors.Error,
    onError = Color.White,
    errorContainer = SolverColors.ErrorDim,
    onErrorContainer = Color(0xFFFECACA)
)

private val AppTypography = Typography(
    titleLarge = TextStyle(
        fontSize = 19.sp,
        fontWeight = FontWeight.Bold,
        color = SolverColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        color = SolverColors.TextPrimary
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
        color = SolverColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontSize = 13.5.sp,
        lineHeight = 20.sp,
        color = SolverColors.TextSecondary
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        color = SolverColors.TextSecondary
    )
)

@Composable
fun AIAutoSolverTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        typography = AppTypography,
        content = content
    )
}
