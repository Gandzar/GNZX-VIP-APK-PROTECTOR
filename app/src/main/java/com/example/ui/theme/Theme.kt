package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val ProtectorColorScheme = lightColorScheme(
    primary = PrimaryIndigo,
    onPrimary = OnPrimaryWhite,
    primaryContainer = PrimaryIndigoDark,
    onPrimaryContainer = OnPrimaryWhite,
    secondary = HeaderDark,
    onSecondary = HeaderOnDark,
    secondaryContainer = SecondarySurface,
    onSecondaryContainer = SecondaryText,
    tertiary = VipBadgeRed,
    onTertiary = VipBadgeText,
    background = AppBackground,
    onBackground = SectionHeaderText,
    surface = CardSurface,
    onSurface = SectionHeaderText,
    surfaceVariant = SecondarySurface,
    onSurfaceVariant = MutedLabelGray,
    outline = CardBorder
)

@Composable
fun GnzxProtectorTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = ProtectorColorScheme,
        typography = AppTypography,
        content = content
    )
}
