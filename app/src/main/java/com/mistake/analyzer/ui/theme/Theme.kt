package com.mistake.analyzer.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * 视觉基准参照 iOS 的系统色板与字号层级。
 *
 * 三个关键差异，也是「原来是 Material 味、现在像 iOS」的原因：
 * 1. 底色用带一点灰的 groupedBackground，卡片是纯白 —— 靠明度差分区，而不是靠阴影；
 * 2. 字号层级按 iOS 的 34 / 28 / 22 / 20 / 17 / 15 / 13 / 12 走，大标题更重、正文更松；
 * 3. 圆角统一在 10～14，配合发丝分隔线，避免 Material 的大圆角与投影。
 */

private val LightColors = lightColorScheme(
    // systemBlue
    primary = Color(0xFF007AFF),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE7F1FF),
    onPrimaryContainer = Color(0xFF003A78),
    // systemGreen
    secondary = Color(0xFF248A3D),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE4F7E8),
    onSecondaryContainer = Color(0xFF0C3B18),
    // systemOrange
    tertiary = Color(0xFFC93400),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFF0E5),
    onTertiaryContainer = Color(0xFF5A1A00),
    // systemRed
    error = Color(0xFFD70015),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFE8E6),
    onErrorContainer = Color(0xFF6B0008),

    background = Color(0xFFF2F2F7),
    onBackground = Color(0xFF000000),
    // 卡片：纯白，不靠阴影
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF000000),
    // 次级文字与填充
    surfaceVariant = Color(0xFFF2F2F7),
    onSurfaceVariant = Color(0xFF8A8A8E),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFFFFFFF),
    // 搜索框与筛选标签的填充色：必须比页面底色（#F2F2F7）更深一档，
    // 否则填充控件会"消失"在背景里
    surfaceContainerHighest = Color(0xFFE3E3E8),
    surfaceContainerLow = Color(0xFFFFFFFF),

    // 发丝分隔线
    outline = Color(0xFFC6C6C8),
    outlineVariant = Color(0xFFE3E3E7),
    scrim = Color(0xFF000000)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF0A84FF),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF10305B),
    onPrimaryContainer = Color(0xFFB9D7FF),
    secondary = Color(0xFF30D158),
    onSecondary = Color(0xFF00390F),
    secondaryContainer = Color(0xFF14331C),
    onSecondaryContainer = Color(0xFFA8F0B8),
    tertiary = Color(0xFFFF9F0A),
    onTertiary = Color(0xFF4A2800),
    tertiaryContainer = Color(0xFF33240A),
    onTertiaryContainer = Color(0xFFFFD8A8),
    error = Color(0xFFFF453A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFF3A1412),
    onErrorContainer = Color(0xFFFFB4AB),

    background = Color(0xFF000000),
    onBackground = Color(0xFFFFFFFF),
    // iOS 深色下的卡片比纯黑略亮
    surface = Color(0xFF1C1C1E),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF1C1C1E),
    onSurfaceVariant = Color(0xFF98989F),
    surfaceContainer = Color(0xFF1C1C1E),
    surfaceContainerHigh = Color(0xFF2C2C2E),
    surfaceContainerHighest = Color(0xFF2C2C2E),
    surfaceContainerLow = Color(0xFF1C1C1E),

    outline = Color(0xFF3A3A3C),
    outlineVariant = Color(0xFF2C2C2E),
    scrim = Color(0xFF000000)
)

/** iOS 的字号层级。大标题收紧字距，正文保持中性。 */
private val AppTypography = Typography(
    displayLarge = TextStyle(
        fontSize = 48.sp, lineHeight = 56.sp, fontWeight = FontWeight.Bold, letterSpacing = -0.5.sp
    ),
    displayMedium = TextStyle(
        fontSize = 40.sp, lineHeight = 48.sp, fontWeight = FontWeight.Bold, letterSpacing = -0.4.sp
    ),
    displaySmall = TextStyle(
        fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight.Bold, letterSpacing = -0.4.sp
    ),
    // Large Title
    headlineLarge = TextStyle(
        fontSize = 34.sp, lineHeight = 41.sp, fontWeight = FontWeight.Bold, letterSpacing = -0.4.sp
    ),
    // Title 1
    headlineMedium = TextStyle(
        fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = -0.3.sp
    ),
    // Title 2
    headlineSmall = TextStyle(
        fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = -0.2.sp
    ),
    // Title 3
    titleLarge = TextStyle(
        fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold, letterSpacing = -0.1.sp
    ),
    // Headline
    titleMedium = TextStyle(
        fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold
    ),
    // Subheadline（半粗）
    titleSmall = TextStyle(
        fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold
    ),
    // Body
    bodyLarge = TextStyle(fontSize = 17.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 21.sp),
    // Footnote
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
    // Button
    labelLarge = TextStyle(
        fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold
    ),
    labelMedium = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
    // Caption
    labelSmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp)
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(18.dp)
)

@Composable
fun MistakeAnalyzerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
