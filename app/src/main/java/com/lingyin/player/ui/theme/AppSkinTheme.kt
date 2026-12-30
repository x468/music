package com.lingyin.player.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

enum class AppSkin(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val isDark: Boolean,
    val previewBg: Color,
    val previewCard: Color,
    val previewAccent: Color,
    val previewText: Color
) {
    MINIMAL_LIGHT(
        id = "MINIMAL_LIGHT",
        displayName = "极简素白",
        subtitle = "清爽通透，专注聆听",
        isDark = false,
        previewBg = Color(0xFFF6F7FB),
        previewCard = Color(0xFFFFFFFF),
        previewAccent = Color(0xFF3A63F4),
        previewText = Color(0xFF171A21)
    ),
    MIDNIGHT_DARK(
        id = "MIDNIGHT_DARK",
        displayName = "深邃暗夜",
        subtitle = "夜间护眼，静谧沉浸",
        isDark = true,
        previewBg = Color(0xFF0D1119),
        previewCard = Color(0xFF171E2C),
        previewAccent = Color(0xFF60A5FA),
        previewText = Color(0xFFF1F5F9)
    ),
    VINTAGE_VINYL(
        id = "VINTAGE_VINYL",
        displayName = "复古黑胶",
        subtitle = "暖棕鎏金，经典质感",
        isDark = true,
        previewBg = Color(0xFF17120E),
        previewCard = Color(0xFF251D17),
        previewAccent = Color(0xFFE3A857),
        previewText = Color(0xFFF6EBDC)
    ),
    MORANDI_ROSE(
        id = "MORANDI_ROSE",
        displayName = "莫兰迪柔粉",
        subtitle = "低饱和温柔灰粉调",
        isDark = false,
        previewBg = Color(0xFFF6EFEF),
        previewCard = Color(0xFFFFFBFB),
        previewAccent = Color(0xFFB56576),
        previewText = Color(0xFF35262B)
    ),
    FOREST_CALM(
        id = "FOREST_CALM",
        displayName = "自然森绿",
        subtitle = "松影青苔，舒缓放松",
        isDark = true,
        previewBg = Color(0xFF0E1A16),
        previewCard = Color(0xFF172923),
        previewAccent = Color(0xFF52B788),
        previewText = Color(0xFFE9F4EE)
    );

    companion object {
        fun fromId(id: String?): AppSkin =
            entries.firstOrNull { it.id == id } ?: MIDNIGHT_DARK
    }
}

data class SkinVisualConfig(
    val skin: AppSkin,
    val hasCustomBackground: Boolean,
    val cardColor: Color,
    val miniPlayerColor: Color,
    val navBarColor: Color,
    val isEffectiveDark: Boolean
)

val LocalSkinVisuals = staticCompositionLocalOf {
    SkinVisualConfig(
        skin = AppSkin.MIDNIGHT_DARK,
        hasCustomBackground = false,
        cardColor = Color(0xFF171E2C),
        miniPlayerColor = Color(0xFF1E2738),
        navBarColor = Color(0xFF111622),
        isEffectiveDark = true
    )
}

private fun buildColorScheme(skin: AppSkin, hasCustomBg: Boolean): ColorScheme {
    if (hasCustomBg) {
        // Frosted dark glass palette so any custom gallery background remains vivid & legible
        return darkColorScheme(
            primary = skin.previewAccent,
            onPrimary = Color(0xFF0C1017),
            primaryContainer = skin.previewAccent.copy(alpha = 0.28f),
            onPrimaryContainer = Color.White,
            secondary = skin.previewAccent.copy(alpha = 0.85f),
            onSecondary = Color(0xFF0C1017),
            background = Color.Transparent,
            onBackground = Color(0xFFF8FAFC),
            surface = Color(0xFF121620).copy(alpha = 0.68f),
            onSurface = Color(0xFFF8FAFC),
            surfaceVariant = Color(0xFF1B2230).copy(alpha = 0.62f),
            onSurfaceVariant = Color(0xFFD0D7E2),
            outline = Color.White.copy(alpha = 0.20f),
            outlineVariant = Color.White.copy(alpha = 0.12f)
        )
    }

    return when (skin) {
        AppSkin.MINIMAL_LIGHT -> lightColorScheme(
            primary = Color(0xFF3A63F4),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFE4ECFF),
            onPrimaryContainer = Color(0xFF162C75),
            secondary = Color(0xFF5D6B82),
            onSecondary = Color.White,
            background = Color(0xFFF6F7FB),
            onBackground = Color(0xFF171A21),
            surface = Color(0xFFFFFFFF),
            onSurface = Color(0xFF171A21),
            surfaceVariant = Color(0xFFEBEEF5),
            onSurfaceVariant = Color(0xFF5E6676),
            outline = Color(0xFFD2D8E4),
            outlineVariant = Color(0xFFE4E8F0)
        )

        AppSkin.MIDNIGHT_DARK -> darkColorScheme(
            primary = Color(0xFF60A5FA),
            onPrimary = Color(0xFF0A192F),
            primaryContainer = Color(0xFF1D3254),
            onPrimaryContainer = Color(0xFFDCEBFF),
            secondary = Color(0xFF94A3B8),
            onSecondary = Color(0xFF0F172A),
            background = Color(0xFF0D1119),
            onBackground = Color(0xFFF1F5F9),
            surface = Color(0xFF151B27),
            onSurface = Color(0xFFF1F5F9),
            surfaceVariant = Color(0xFF1E2636),
            onSurfaceVariant = Color(0xFF9AA7BD),
            outline = Color(0xFF334155),
            outlineVariant = Color(0xFF232C3F)
        )

        AppSkin.VINTAGE_VINYL -> darkColorScheme(
            primary = Color(0xFFE3A857),
            onPrimary = Color(0xFF261705),
            primaryContainer = Color(0xFF422E16),
            onPrimaryContainer = Color(0xFFFFE4BE),
            secondary = Color(0xFFC5A888),
            onSecondary = Color(0xFF22160A),
            background = Color(0xFF17120E),
            onBackground = Color(0xFFF6EBDC),
            surface = Color(0xFF221B15),
            onSurface = Color(0xFFF6EBDC),
            surfaceVariant = Color(0xFF2E241C),
            onSurfaceVariant = Color(0xFFC2B19E),
            outline = Color(0xFF4C3C2E),
            outlineVariant = Color(0xFF352A20)
        )

        AppSkin.MORANDI_ROSE -> lightColorScheme(
            primary = Color(0xFFB56576),
            onPrimary = Color.White,
            primaryContainer = Color(0xFFF2D8DE),
            onPrimaryContainer = Color(0xFF53232E),
            secondary = Color(0xFF8C6D75),
            onSecondary = Color.White,
            background = Color(0xFFF6EFEF),
            onBackground = Color(0xFF35262B),
            surface = Color(0xFFFFFBFB),
            onSurface = Color(0xFF35262B),
            surfaceVariant = Color(0xFFEDE1E3),
            onSurfaceVariant = Color(0xFF7B646B),
            outline = Color(0xFFD5C1C6),
            outlineVariant = Color(0xFFE6D6DA)
        )

        AppSkin.FOREST_CALM -> darkColorScheme(
            primary = Color(0xFF52B788),
            onPrimary = Color(0xFF072317),
            primaryContainer = Color(0xFF1A3F2F),
            onPrimaryContainer = Color(0xFFD5F5E4),
            secondary = Color(0xFF8FB8A4),
            onSecondary = Color(0xFF0C2218),
            background = Color(0xFF0E1A16),
            onBackground = Color(0xFFE9F4EE),
            surface = Color(0xFF15251F),
            onSurface = Color(0xFFE9F4EE),
            surfaceVariant = Color(0xFF1E332B),
            onSurfaceVariant = Color(0xFF9CB8A9),
            outline = Color(0xFF304F43),
            outlineVariant = Color(0xFF223930)
        )
    }
}

private val LingYinTypography = Typography(
    headlineMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

@Composable
fun LingYinTheme(
    skin: AppSkin,
    hasCustomBackground: Boolean,
    content: @Composable () -> Unit
) {
    val colorScheme = buildColorScheme(skin, hasCustomBackground)
    val visuals = if (hasCustomBackground) {
        SkinVisualConfig(
            skin = skin,
            hasCustomBackground = true,
            cardColor = Color(0xFF10151F).copy(alpha = 0.52f),
            miniPlayerColor = Color(0xFF131926).copy(alpha = 0.78f),
            navBarColor = Color(0xFF0E131D).copy(alpha = 0.78f),
            isEffectiveDark = true
        )
    } else {
        SkinVisualConfig(
            skin = skin,
            hasCustomBackground = false,
            cardColor = colorScheme.surface,
            miniPlayerColor = colorScheme.surfaceVariant,
            navBarColor = colorScheme.surface,
            isEffectiveDark = skin.isDark
        )
    }

    CompositionLocalProvider(LocalSkinVisuals provides visuals) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = LingYinTypography,
            content = content
        )
    }
}
