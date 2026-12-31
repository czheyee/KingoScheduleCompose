package com.kingoschedule.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * 严格对标 ColorOS 17「白色光场」真机视觉规范（ColorOS 系统蓝主题，零绿色元素）：
 * - 浅色模式：#F5F5F6 暖瓷白底 + #FFFFFF 纯平大圆角卡片 + 135° 纯白高光折射悬浮毛玻璃
 * - 深色模式：#000000 纯黑 OLED 底 + #19191B 哑光深炭灰卡片 + 135° 纯白高光折射烟熏毛玻璃
 */
@Immutable
data class ColorOsTokens(
    val isDark: Boolean,
    val canvas: Color,
    val card: Color,
    val divider: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val pillInactiveBg: Color,
    val pillInactiveText: Color,
    val accentBlue: Color,
    val accentBlueSoftBg: Color,
    val accentBlueSoftText: Color,
    val accentWarmBg: Color,
    val accentWarmText: Color,
    val dangerRed: Color,
    val glassBg: Color,
    val glassRimTopLeft: Color,
    val glassRimMid: Color,
    val glassRimBottomRight: Color,
    val dockActiveIcon: Color,
    val dockInactiveIcon: Color
)

private val LightColorOsTokens = ColorOsTokens(
    isDark = false,
    canvas = Color(0xFFF5F5F6),
    card = Color(0xFFFFFFFF),
    divider = Color(0xFFF0F0F3),
    textPrimary = Color(0xFF111113),
    textSecondary = Color(0xFF888890),
    pillInactiveBg = Color(0xFFEAEAEF),
    pillInactiveText = Color(0xFF5F5F66),
    accentBlue = Color(0xFF2D7EFC),
    accentBlueSoftBg = Color(0xFFEAF2FF),
    accentBlueSoftText = Color(0xFF1E5EC8),
    accentWarmBg = Color(0xFFFFF0E8),
    accentWarmText = Color(0xFFE66A2E),
    dangerRed = Color(0xFFEE3F33),
    glassBg = Color(0xE8FFFFFF),
    glassRimTopLeft = Color(0xFFFFFFFF),
    glassRimMid = Color(0x66FFFFFF),
    glassRimBottomRight = Color(0xEBFFFFFF),
    dockActiveIcon = Color(0xFF111113),
    dockInactiveIcon = Color(0xFF66666E)
)

private val DarkColorOsTokens = ColorOsTokens(
    isDark = true,
    canvas = Color(0xFF000000),
    card = Color(0xFF19191B),
    divider = Color(0xFF28282C),
    textPrimary = Color(0xFFF5F5F7),
    textSecondary = Color(0xFF8E8E94),
    pillInactiveBg = Color(0xFF242428),
    pillInactiveText = Color(0xFFA0A0A8),
    accentBlue = Color(0xFF3B88FF),
    accentBlueSoftBg = Color(0xFF1B2E4B),
    accentBlueSoftText = Color(0xFF79B4FF),
    accentWarmBg = Color(0xFF3B2418),
    accentWarmText = Color(0xFFFF9A62),
    dangerRed = Color(0xFFFF5247),
    glassBg = Color(0xD9242428),
    glassRimTopLeft = Color(0x73FFFFFF),
    glassRimMid = Color(0x14FFFFFF),
    glassRimBottomRight = Color(0x57FFFFFF),
    dockActiveIcon = Color(0xFFFFFFFF),
    dockInactiveIcon = Color(0xFF8E8E94)
)

val LocalColorOsTokens = staticCompositionLocalOf { LightColorOsTokens }

/**
 * 课程格子柔和粉彩色盘（仅含蓝、靛、紫、暖橙、琥珀、冷灰系，无绿色）。
 */
data class CourseBlockColors(val container: Color, val content: Color)

fun coursePalette(isDark: Boolean): List<CourseBlockColors> = if (!isDark) {
    listOf(
        CourseBlockColors(Color(0xFFEAF2FF), Color(0xFF1D58C4)), // 天青蓝
        CourseBlockColors(Color(0xFFF1ECFF), Color(0xFF5D38B8)), // 淡薰衣草紫
        CourseBlockColors(Color(0xFFE8F6FF), Color(0xFF0F6B9E)), // 冰川浅蓝
        CourseBlockColors(Color(0xFFFFF1E8), Color(0xFFC85A22)), // 暖杏橙
        CourseBlockColors(Color(0xFFEEF1FA), Color(0xFF3B4F9E)), // 暮云靛蓝
        CourseBlockColors(Color(0xFFFFF6E5), Color(0xFFA3660E)), // 浅琥珀
        CourseBlockColors(Color(0xFFFCEEF5), Color(0xFFB3386E)), // 柔和樱粉
        CourseBlockColors(Color(0xFFF0F2F5), Color(0xFF474C57))  // 银灰蓝
    )
} else {
    listOf(
        CourseBlockColors(Color(0xFF162742), Color(0xFF82B8FF)),
        CourseBlockColors(Color(0xFF251B3D), Color(0xFFBBA3FF)),
        CourseBlockColors(Color(0xFF142B3A), Color(0xFF7AD2F8)),
        CourseBlockColors(Color(0xFF382216), Color(0xFFFFA573)),
        CourseBlockColors(Color(0xFF1C233B), Color(0xFF9AAEFF)),
        CourseBlockColors(Color(0xFF342914), Color(0xFFFFCA70)),
        CourseBlockColors(Color(0xFF381A28), Color(0xFFFF96C2)),
        CourseBlockColors(Color(0xFF24262C), Color(0xFFC7CCD6))
    )
}

@Composable
fun KingoColorOsTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val tokens = if (darkTheme) DarkColorOsTokens else LightColorOsTokens
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = tokens.accentBlue,
            onPrimary = Color.White,
            background = tokens.canvas,
            surface = tokens.card,
            onBackground = tokens.textPrimary,
            onSurface = tokens.textPrimary
        )
    } else {
        lightColorScheme(
            primary = tokens.accentBlue,
            onPrimary = Color.White,
            background = tokens.canvas,
            surface = tokens.card,
            onBackground = tokens.textPrimary,
            onSurface = tokens.textPrimary
        )
    }

    CompositionLocalProvider(LocalColorOsTokens provides tokens) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content
        )
    }
}
