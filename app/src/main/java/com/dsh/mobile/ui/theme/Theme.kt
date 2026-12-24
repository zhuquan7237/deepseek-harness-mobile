package com.dsh.mobile.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.Shapes
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * DSH desktop semantic palette: neutral surfaces, contrast primary actions, business blue.
 * Mirrors the desktop's semantic tokens, with brighter readable text on mobile.
 * Theme mode still follows the system unless the user explicitly chooses one;
 * status, destructive actions and code retain their own semantic colors.
 */
data class DshPalette(
    val dark: Boolean,
    // ── 基础三件套 ──
    val bg: Color,
    val sidebarBg: Color,
    val surface: Color,
    val surfaceHi: Color,
    // ── 文字层级 ──
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    // ── 用户消息 ──
    val bubbleUser: Color,
    val bubbleUserText: Color,
    // ── 强调与行动 ──
    val accent: Color,
    val onAccent: Color,
    val primaryBtn: Color,
    val onPrimaryBtn: Color,
    // ── 状态 ──
    val danger: Color,
    val online: Color,
    val offline: Color,
    val warn: Color,
    // ── 遮罩与轻提示 ──
    val scrim: Color,
    val toastBg: Color,
    val toastText: Color,
    // ── 语义扩展 ──
    val assistantBg: Color,
    val traceBg: Color,
    val traceRail: Color,
    val toolBg: Color,
    val codeBg: Color,
    val codeText: Color,
    val divider: Color,
    val outline: Color,
    val selectedBg: Color,
    val selectedFg: Color,
    val focusRing: Color,
    val link: Color,
    val gold: Color,
    val seal: Color,
    val errorBg: Color,
    val warningBg: Color,
    val successBg: Color,
    val dangerBtn: Color,
    val onDangerBtn: Color,
    val scrollThumb: Color,
    val selectionBg: Color,
    val onSelection: Color,
    val pressedOverlay: Color,
    val disabledBg: Color,
    val disabledFg: Color,
    val previewMat: Color,
)

/** Desktop light: white conversation canvas, pale neutral sidebar. */
val LightPalette = DshPalette(
    dark = false,
    bg = Color(0xFFFFFFFF),
    sidebarBg = Color(0xFFF9FAFB),
    surface = Color(0xFFFFFFFF),
    surfaceHi = Color(0xFFF5F6F7),
    textPrimary = Color(0xFF0F1115),
    textSecondary = Color(0xFF50555C),
    textTertiary = Color(0xFF64696F),
    bubbleUser = Color(0xFFEDF3FE),
    bubbleUserText = Color(0xFF0F1115),
    accent = Color(0xFF356ACD),
    onAccent = Color(0xFFFFFFFF),
    primaryBtn = Color(0xFF0F1115),
    onPrimaryBtn = Color(0xFFFFFFFF),
    danger = Color(0xFFB32630),
    online = Color(0xFF177247),
    offline = Color(0xFF64696F),
    warn = Color(0xFF855B11),
    scrim = Color(0x66000000),
    toastBg = Color(0xFF353638),
    toastText = Color(0xFFFFFFFF),
    assistantBg = Color(0xFFFFFFFF),
    traceBg = Color(0xFFF9FAFB),
    traceRail = Color(0xFF979DA6),
    toolBg = Color(0xFFF5F6F7),
    codeBg = Color(0xFFF9FAFB),
    codeText = Color(0xFF0F1115),
    divider = Color(0xFFE1E5EE),
    outline = Color(0xFF979DA6),
    selectedBg = Color(0xFFE4EDFD),
    selectedFg = Color(0xFF294D9A),
    focusRing = Color(0xFF4176E6),
    link = Color(0xFF356ACD),
    gold = Color(0xFF855B11),
    seal = Color(0xFF356ACD),
    errorBg = Color(0xFFFEF2F2),
    warningBg = Color(0xFFFEF5E7),
    successBg = Color(0xFFE6FAED),
    dangerBtn = Color(0xFFB32630),
    onDangerBtn = Color(0xFFFFFFFF),
    scrollThumb = Color(0xFFADB2B8),
    selectionBg = Color(0xFFD3E2FF),
    onSelection = Color(0xFF0F1115),
    pressedOverlay = Color(0x14203B6A),
    disabledBg = Color(0xFFEBEEF2),
    disabledFg = Color(0xFF64696F),
    previewMat = Color(0xFFEBEEF2),
)

/** Desktop dark: neutral charcoal layers, crisp contrast actions. */
val DarkPalette = DshPalette(
    dark = true,
    bg = Color(0xFF151517),
    sidebarBg = Color(0xFF1B1B1C),
    surface = Color(0xFF232324),
    surfaceHi = Color(0xFF353638),
    textPrimary = Color(0xFFF9FAFB),
    textSecondary = Color(0xFFCFD3D6),
    textTertiary = Color(0xFFADB2B8),
    bubbleUser = Color(0xFF283142),
    bubbleUserText = Color(0xFFF9FAFB),
    accent = Color(0xFF7AAAFF),
    onAccent = Color(0xFF0F1115),
    primaryBtn = Color(0xFFF9FAFB),
    onPrimaryBtn = Color(0xFF151517),
    danger = Color(0xFFFF9292),
    online = Color(0xFF78D69C),
    offline = Color(0xFFADB2B8),
    warn = Color(0xFFF7C56B),
    scrim = Color(0x99000000),
    toastBg = Color(0xFFF9FAFB),
    toastText = Color(0xFF151517),
    assistantBg = Color(0xFF151517),
    traceBg = Color(0xFF232324),
    traceRail = Color(0xFF81858C),
    toolBg = Color(0xFF2C2C2E),
    codeBg = Color(0xFF1B1B1C),
    codeText = Color(0xFFF9FAFB),
    divider = Color(0xFF414245),
    outline = Color(0xFF81858C),
    selectedBg = Color(0xFF34415B),
    selectedFg = Color(0xFFD3E2FF),
    focusRing = Color(0xFF7AAAFF),
    link = Color(0xFF7AAAFF),
    gold = Color(0xFFF7C56B),
    seal = Color(0xFF7AAAFF),
    errorBg = Color(0xFF3D2426),
    warningBg = Color(0xFF352D20),
    successBg = Color(0xFF233C2C),
    dangerBtn = Color(0xFFB32630),
    onDangerBtn = Color(0xFFFFFFFF),
    scrollThumb = Color(0xFF81858C),
    selectionBg = Color(0xFF34415B),
    onSelection = Color(0xFFF9FAFB),
    pressedOverlay = Color(0x14DAE5FF),
    disabledBg = Color(0xFF353638),
    disabledFg = Color(0xFFADB2B8),
    previewMat = Color(0xFF232324),
)

val LocalDsh = staticCompositionLocalOf { LightPalette }

/** Official desktop radius hierarchy, with a separate 48dp touch-target constraint. */
object DshShape {
    val xs = RoundedCornerShape(4.dp)
    val control = RoundedCornerShape(8.dp)
    val card = RoundedCornerShape(12.dp)
    val bubble = RoundedCornerShape(16.dp)
    val composer = RoundedCornerShape(20.dp)
    val sheet = RoundedCornerShape(28.dp)
}

private val DshShapes = Shapes(
    extraSmall = DshShape.xs,
    small = DshShape.control,
    medium = DshShape.card,
    large = DshShape.bubble,
    extraLarge = DshShape.composer,
)

/**
 * 排印阶梯：正文 400、操作 500、标题 600；
 * 不靠满屏加粗建立层级，不打包字体，品牌感来自疏密与节奏。
 * 零新增字体资源 —— 系统字体（MiSans）承载全部风格。
 */
private val DshTypography = Typography(
    displayMedium = TextStyle(fontSize = 40.sp, lineHeight = 48.sp, fontWeight = FontWeight.Normal),
    displaySmall = TextStyle(fontSize = 32.sp, lineHeight = 42.sp, fontWeight = FontWeight.Normal, letterSpacing = 0.4.sp),
    headlineMedium = TextStyle(fontSize = 26.sp, lineHeight = 36.sp, fontWeight = FontWeight.Medium),
    titleLarge = TextStyle(fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 18.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 26.sp),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 13.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 12.sp, lineHeight = 18.sp),
)

@Composable
fun DshTheme(themeMode: String, content: @Composable () -> Unit) {
    val dark = when (themeMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val palette = if (dark) DarkPalette else LightPalette
    // Material3 全量桥接：不给开关、下拉、抽屉、选择控件留任何默认紫/冷灰的余地。
    val scheme = if (dark) {
        darkColorScheme(
            primary = palette.primaryBtn,
            onPrimary = palette.onPrimaryBtn,
            primaryContainer = palette.selectedBg,
            onPrimaryContainer = palette.selectedFg,
            inversePrimary = palette.primaryBtn,
            secondary = palette.surfaceHi,
            onSecondary = palette.textPrimary,
            secondaryContainer = palette.selectedBg,
            onSecondaryContainer = palette.selectedFg,
            tertiary = palette.surfaceHi,
            onTertiary = palette.textPrimary,
            tertiaryContainer = palette.surfaceHi,
            onTertiaryContainer = palette.textPrimary,
            background = palette.bg,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceHi,
            onSurfaceVariant = palette.textSecondary,
            surfaceTint = palette.surface,
            inverseSurface = palette.toastBg,
            inverseOnSurface = palette.toastText,
            error = palette.danger,
            onError = palette.onDangerBtn,
            errorContainer = palette.errorBg,
            onErrorContainer = palette.textPrimary,
            outline = palette.outline,
            outlineVariant = palette.divider,
            scrim = palette.scrim,
            surfaceBright = palette.surfaceHi,
            surfaceDim = palette.bg,
            surfaceContainerLowest = palette.bg,
            surfaceContainerLow = palette.surface,
            surfaceContainer = palette.surface,
            surfaceContainerHigh = palette.surfaceHi,
            surfaceContainerHighest = palette.surfaceHi,
        )
    } else {
        lightColorScheme(
            primary = palette.primaryBtn,
            onPrimary = palette.onPrimaryBtn,
            primaryContainer = palette.selectedBg,
            onPrimaryContainer = palette.selectedFg,
            inversePrimary = palette.primaryBtn,
            secondary = palette.surfaceHi,
            onSecondary = palette.textPrimary,
            secondaryContainer = palette.selectedBg,
            onSecondaryContainer = palette.selectedFg,
            tertiary = palette.surfaceHi,
            onTertiary = palette.textPrimary,
            tertiaryContainer = palette.surfaceHi,
            onTertiaryContainer = palette.textPrimary,
            background = palette.bg,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceHi,
            onSurfaceVariant = palette.textSecondary,
            surfaceTint = palette.surface,
            inverseSurface = palette.toastBg,
            inverseOnSurface = palette.toastText,
            error = palette.danger,
            onError = palette.onDangerBtn,
            errorContainer = palette.errorBg,
            onErrorContainer = palette.textPrimary,
            outline = palette.outline,
            outlineVariant = palette.divider,
            scrim = palette.scrim,
            surfaceBright = palette.surface,
            surfaceDim = palette.surfaceHi,
            surfaceContainerLowest = palette.surface,
            surfaceContainerLow = palette.surface,
            surfaceContainer = palette.bg,
            surfaceContainerHigh = palette.surfaceHi,
            surfaceContainerHighest = palette.surfaceHi,
        )
    }
    CompositionLocalProvider(LocalDsh provides palette) {
        MaterialTheme(colorScheme = scheme, typography = DshTypography, shapes = DshShapes, content = content)
    }
}
