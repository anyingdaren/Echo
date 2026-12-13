package com.echo.tutor.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Echo 的设计 token。v0.9.0 起这里是唯一的颜色/字号/圆角来源。
 *
 * 取向（研究 Duolingo 后定的）：
 * - **一个强调色**：藏青。Duolingo 全 App 只有一个饱和绿，我们只有一个饱和藏青；
 *   语义色只有两个——绿=改对了，红=划掉。米黄不再做底色，只做 6dp 圆点。
 * - **厚按钮**：主按钮带一条更深的底边，按下去脸会沉下去（见 ChunkyButton）。
 *   这是 Duolingo 最有辨识度的结构语言，比投影更轻、比扁平更有"可按"的暗示。
 * - **墨不是纯黑**：正文 #1A1C1E，次级 #4B4E52（Duolingo 的 eel 思路）。
 * - **对比度全部过 AA**：Muted 5.1:1、Faint 4.8:1，禁用态深字浅底。
 */
object C {
    val Bg = Color(0xFFFAFAF9)
    val Card = Color(0xFFFFFFFF)
    val Line = Color(0xFFECEBE7)
    val Ink = Color(0xFF1A1C1E)
    val InkSoft = Color(0xFF4B4E52)
    val Muted = Color(0xFF6E7175)
    val User = Color(0xFF1B3550)

    /** 主按钮的底边（厚按钮的"厚度"） */
    val UserEdge = Color(0xFF122539)
    /** 选中态的浅染底（Duolingo 选项卡那种"被选中"的蓝底，换成我们的藏青系） */
    val UserSoft = Color(0xFFE8EEF5)

    val EchoBg = Color(0xFFF2F1EE)
    val EchoLine = Color(0xFFD9D6CF)

    val WarnBg = Color(0xFFFFF9EC)
    val WarnLine = Color(0xFFF0E2C0)
    val Warn = Color(0xFFB7791F)
    val WarnInk = Color(0xFF8A6A1E)

    val Del = Color(0xFFA33A2E)
    val Add = Color(0xFF10715A)
    val AddBg = Color(0xFFEAF5F0)
    val AddLine = Color(0xFFBFE0D2)

    /** 第三级文字：时间、脚注。4.8:1，过 AA */
    val Faint = Color(0xFF74777B)

    /** 禁用态：浅底 + 深字（旧版白字浅底只有 1.66:1） */
    val DisableFace = Color(0xFFE7E8EA)
    val DisableEdge = Color(0xFFD5D7DA)
    val DisableInk = Color(0xFF6E7276)
}

/** 六级字号。组件里不要再手挑字号，从这里取 */
val EchoType = Typography(
    displaySmall = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold),
    titleSmall = TextStyle(fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 17.sp, lineHeight = 28.sp, letterSpacing = (-0.15).sp),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
    labelLarge = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.3.sp),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
)

/** 五种圆角：标签 6 / 输入 12 / 卡片与按钮 16 / 气泡 20 / 底部面板 24 */
val EchoShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

private val Scheme = lightColorScheme(
    primary = C.User,
    onPrimary = Color.White,
    primaryContainer = C.UserSoft,
    onPrimaryContainer = C.User,
    secondary = C.Add,
    onSecondary = Color.White,
    secondaryContainer = C.AddBg,
    onSecondaryContainer = C.Add,
    tertiary = C.Warn,
    onTertiary = Color.White,
    tertiaryContainer = C.WarnBg,
    onTertiaryContainer = C.WarnInk,
    background = C.Bg,
    onBackground = C.Ink,
    surface = C.Card,
    onSurface = C.Ink,
    surfaceVariant = C.EchoBg,
    onSurfaceVariant = C.InkSoft,
    outline = C.Line,
    outlineVariant = C.Line,
    error = C.Del,
    onError = Color.White,
    errorContainer = Color(0xFFFBEDEA),
    onErrorContainer = C.Del,
    inverseSurface = C.Ink,
    inverseOnSurface = C.Bg,
)

@Composable
fun EchoTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = EchoType, shapes = EchoShapes, content = content)
}
