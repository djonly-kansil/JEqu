package com.jequ.equaliser.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.jequ.equaliser.data.repository.AccentTheme
import com.jequ.equaliser.data.repository.ThemeMode

@Composable
fun JEquTheme(
  themeMode: ThemeMode = ThemeMode.DARK,
  accentTheme: AccentTheme = AccentTheme.CYAN,
  content: @Composable () -> Unit,
) {
  val isDark = when (themeMode) {
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
    ThemeMode.FOLLOW_SYSTEM -> isSystemInDarkTheme()
  }

  val primary = when (accentTheme) {
    AccentTheme.CYAN -> if (isDark) CyanAccent else CyanAccentDark
    AccentTheme.AMBER -> if (isDark) AmberAccent else AmberAccentDark
    AccentTheme.EMERALD -> if (isDark) EmeraldAccent else EmeraldAccentDark
    AccentTheme.VIOLET -> if (isDark) VioletAccent else VioletAccentDark
  }

  val secondary = when (accentTheme) {
    AccentTheme.CYAN -> AmberAccent
    AccentTheme.AMBER -> CyanAccent
    AccentTheme.EMERALD -> CyanAccent
    AccentTheme.VIOLET -> CyanAccent
  }

  val colorScheme = if (isDark) {
    darkColorScheme(
      primary = primary,
      onPrimary = ObsidianBg,
      primaryContainer = primary.copy(alpha = 0.16f),
      onPrimaryContainer = primary,
      secondary = secondary,
      onSecondary = ObsidianBg,
      secondaryContainer = secondary.copy(alpha = 0.15f),
      onSecondaryContainer = secondary,
      background = ObsidianBg,
      onBackground = TextPrimaryDark,
      surface = CarbonSurface,
      onSurface = TextPrimaryDark,
      surfaceVariant = SlateSurfaceVariant,
      onSurfaceVariant = TextSecondaryDark,
      surfaceContainerHigh = ElevatedCard,
      outline = OutlineSubtle,
      error = MeterClipRed,
      onError = Color.White,
    )
  } else {
    lightColorScheme(
      primary = primary,
      onPrimary = Color.White,
      primaryContainer = primary.copy(alpha = 0.14f),
      onPrimaryContainer = primary,
      secondary = secondary,
      onSecondary = Color.Black,
      background = LightBg,
      onBackground = TextPrimaryLight,
      surface = LightSurface,
      onSurface = TextPrimaryLight,
      surfaceVariant = LightSurfaceVariant,
      onSurfaceVariant = TextSecondaryLight,
      outline = LightOutline,
      error = MeterClipRed,
      onError = Color.White,
    )
  }

  MaterialTheme(
    colorScheme = colorScheme,
    typography = JEquTypography,
    content = content,
  )
}
