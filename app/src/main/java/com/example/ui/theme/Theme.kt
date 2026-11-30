package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.example.model.DashboardTheme

data class RacingAccentColors(
    val regenGreen: Color,
    val hazardAmber: Color,
    val brakeRed: Color,
    val hudScrim: Color,
    val isNight: Boolean
)

val LocalRacingAccents = staticCompositionLocalOf {
    RacingAccentColors(
        regenGreen = RegenEmerald,
        hazardAmber = HazardAmber,
        brakeRed = SignalCrimson,
        hudScrim = Color(0xCC000000),
        isNight = true
    )
}

private val AmoledNightColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = AmoledBlack,
    primaryContainer = ElectricCyanDim,
    onPrimaryContainer = AmoledInkPrimary,
    secondary = RegenEmerald,
    onSecondary = AmoledBlack,
    tertiary = HazardAmber,
    onTertiary = AmoledBlack,
    background = AmoledBlack,
    onBackground = AmoledInkPrimary,
    surface = AmoledSurface,
    onSurface = AmoledInkPrimary,
    surfaceVariant = AmoledSurfaceHigh,
    onSurfaceVariant = AmoledInkSecondary,
    outline = AmoledOutline,
    error = SignalCrimson,
    onError = AmoledInkPrimary
)

private val DayHighContrastColorScheme = lightColorScheme(
    primary = DayCobalt,
    onPrimary = DaySurface,
    primaryContainer = DayCobaltContainer,
    onPrimaryContainer = DayInkPrimary,
    secondary = DayEmerald,
    onSecondary = DaySurface,
    tertiary = DayAmber,
    onTertiary = DaySurface,
    background = DayBg,
    onBackground = DayInkPrimary,
    surface = DaySurface,
    onSurface = DayInkPrimary,
    surfaceVariant = DaySurfaceHigh,
    onSurfaceVariant = DayInkSecondary,
    outline = DayOutline,
    error = DayCrimson,
    onError = DaySurface
)

@Composable
fun OlaScootRacerTheme(
    dashboardTheme: DashboardTheme = DashboardTheme.AMOLED_NIGHT,
    content: @Composable () -> Unit
) {
    val isNight = dashboardTheme == DashboardTheme.AMOLED_NIGHT
    val colorScheme = if (isNight) AmoledNightColorScheme else DayHighContrastColorScheme
    val accents = if (isNight) {
        RacingAccentColors(
            regenGreen = RegenEmerald,
            hazardAmber = HazardAmber,
            brakeRed = SignalCrimson,
            hudScrim = Color(0xCC03060C),
            isNight = true
        )
    } else {
        RacingAccentColors(
            regenGreen = DayEmerald,
            hazardAmber = DayAmber,
            brakeRed = DayCrimson,
            hudScrim = Color(0xE0F6FAFF),
            isNight = false
        )
    }

    CompositionLocalProvider(LocalRacingAccents provides accents) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            content = content
        )
    }
}
