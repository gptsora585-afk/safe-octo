package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val CalcVaultDarkColorScheme = darkColorScheme(
    primary = CalcAmber,
    onPrimary = CalcOnAmber,
    primaryContainer = CalcAmberContainer,
    onPrimaryContainer = CalcOperatorTint,
    secondary = VaultTeal,
    onSecondary = VaultOnTeal,
    secondaryContainer = VaultTealContainer,
    onSecondaryContainer = VaultTeal,
    tertiary = VaultTealMuted,
    onTertiary = VaultOnTeal,
    background = ObsidianBase,
    onBackground = InkPrimary,
    surface = ObsidianSurface,
    onSurface = InkPrimary,
    surfaceVariant = ObsidianContainer,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = ObsidianBase,
    surfaceContainerLow = ObsidianContainerLow,
    surfaceContainer = ObsidianContainer,
    surfaceContainerHigh = ObsidianContainerHigh,
    surfaceContainerHighest = ObsidianContainerHighest,
    outline = OutlineSubtle,
    outlineVariant = OutlineVariantDark,
    error = VaultError,
    onError = VaultOnError,
    errorContainer = VaultErrorContainer,
    onErrorContainer = VaultError,
)

@Composable
fun CalcVaultTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = CalcVaultDarkColorScheme,
        typography = CalcVaultTypography,
        content = content,
    )
}
