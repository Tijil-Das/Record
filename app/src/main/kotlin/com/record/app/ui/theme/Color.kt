package com.record.app.ui.theme

import androidx.compose.ui.graphics.Color

// Light theme palette (tinted warm neutrals + deep teal brand hue)
val LightBackground = Color(0xFFF6F5F2)
val LightSurface = Color(0xFFF6F5F2)
val LightSurfaceContainerLowest = Color(0xFFFFFFFF)
val LightSurfaceContainerLow = Color(0xFFF1EFEA)
val LightSurfaceContainer = Color(0xFFEBE8E2)
val LightSurfaceContainerHigh = Color(0xFFE4E1DA)
val LightSurfaceContainerHighest = Color(0xFFDCD8D0)
val LightInk = Color(0xFF14181F)
val LightSecondaryText = Color(0xFF555D69)
val LightOutline = Color(0xFFC9C6BE)
val LightDivider = Color(0xFFE4E1DA)
val LightAccent = Color(0xFF0E6B63)
val LightPrimaryContainer = Color(0xFFCCEBE8)
val LightOnPrimaryContainer = Color(0xFF003733)
val LightSecondary = Color(0xFF4A6360)
val LightSecondaryContainer = Color(0xFFDCE5E3)
val LightSuccess = Color(0xFF187A44)
val LightSuccessContainer = Color(0xFFD8F3E3)
val LightOnSuccessContainer = Color(0xFF0A3D21)
val LightWarning = Color(0xFF9A5B00)
val LightWarningIndicator = Color(0xFFD98E04)
val LightWarningContainer = Color(0xFFFDF0D5)
val LightOnWarningContainer = Color(0xFF5C3800)
val LightError = Color(0xFFBA2E2E)
val LightErrorContainer = Color(0xFFFBEAEA)
val LightOnErrorContainer = Color(0xFF6E1616)

// Dark theme palette (desaturated teal + layered dark slate neutrals)
val DarkBackground = Color(0xFF0F1213)
val DarkSurface = Color(0xFF0F1213)
val DarkSurfaceContainerLowest = Color(0xFF0A0C0D)
val DarkSurfaceContainerLow = Color(0xFF171B1D)
val DarkSurfaceContainer = Color(0xFF1C2124)
val DarkSurfaceContainerHigh = Color(0xFF242A2E)
val DarkSurfaceContainerHighest = Color(0xFF2D3439)
val DarkInk = Color(0xFFECEFF1)
val DarkSecondaryText = Color(0xFFA6B0B7)
val DarkOutline = Color(0xFF3E474D)
val DarkDivider = Color(0xFF282F34)
val DarkAccent = Color(0xFF4FC3B5)
val DarkOnPrimary = Color(0xFF003733)
val DarkPrimaryContainer = Color(0xFF0D4A44)
val DarkOnPrimaryContainer = Color(0xFFCCEBE8)
val DarkSecondary = Color(0xFF8CA3A0)
val DarkSecondaryContainer = Color(0xFF252E2D)
val DarkOnSecondaryContainer = Color(0xFFDCE5E3)
val DarkSuccess = Color(0xFF3DBE7A)
val DarkOnSuccess = Color(0xFF00381C)
val DarkSuccessContainer = Color(0xFF143B26)
val DarkOnSuccessContainer = Color(0xFFA7F3C9)
val DarkWarning = Color(0xFFF5B747)
val DarkWarningIndicator = Color(0xFFF5B747)
val DarkWarningContainer = Color(0xFF3B2908)
val DarkOnWarningContainer = Color(0xFFFCDFA6)
val DarkError = Color(0xFFF29B9B)
val DarkOnError = Color(0xFF5E1111)
val DarkErrorContainer = Color(0xFF3D1818)
val DarkOnErrorContainer = Color(0xFFFCDCDC)

// Camera & media viewer overlay tokens (always dark backdrop)
object CameraColors {
    val Backdrop = Color(0xFF000000)
    val Scrim = Color(0x8C000000)
    val ScrimLight = Color(0x59000000)
    val OnOverlay = Color(0xFFFFFFFF)
    val OnOverlayMuted = Color(0xBFFFFFFF)
    val SurfaceChip = Color(0xEBFFFFFF)
    val OnSurfaceChip = Color(0xFF14181F)
    val ShutterInnerBorder = Color(0x24000000)
    val RecordRed = Color(0xFFC93B3B)
    val PlaceholderDark = Color(0xFF242A2E)
}

data class AvatarTone(
    val container: Color,
    val content: Color
)

// 8 muted non-purple avatar tone pairs verified for >= 4.5:1 text contrast
val LightAvatarTones = listOf(
    AvatarTone(container = Color(0xFFE0E8EE), content = Color(0xFF2B4457)), // slate
    AvatarTone(container = Color(0xFFEDE4D8), content = Color(0xFF594025)), // warm umber
    AvatarTone(container = Color(0xFFDCF0E4), content = Color(0xFF1C5336)), // forest sage
    AvatarTone(container = Color(0xFFD9ECEA), content = Color(0xFF154E48)), // sea-glass teal
    AvatarTone(container = Color(0xFFF2E2DE), content = Color(0xFF66332B)), // terracotta
    AvatarTone(container = Color(0xFFE5EAD9), content = Color(0xFF3F4F24)), // olive
    AvatarTone(container = Color(0xFFDFE6F0), content = Color(0xFF2A4261)), // steel blue
    AvatarTone(container = Color(0xFFF0E4D8), content = Color(0xFF5E3F24))  // sandstone
)

val DarkAvatarTones = listOf(
    AvatarTone(container = Color(0xFF22303C), content = Color(0xFFB5CDE0)), // slate
    AvatarTone(container = Color(0xFF33291E), content = Color(0xFFDFC7AA)), // warm umber
    AvatarTone(container = Color(0xFF1B3326), content = Color(0xFFA7D9BD)), // forest sage
    AvatarTone(container = Color(0xFF173330), content = Color(0xFF9CD8D1)), // sea-glass teal
    AvatarTone(container = Color(0xFF382320), content = Color(0xFFE6B9B2)), // terracotta
    AvatarTone(container = Color(0xFF28301C), content = Color(0xFFC8D6AE)), // olive
    AvatarTone(container = Color(0xFF202C3D), content = Color(0xFFB3C8E6)), // steel blue
    AvatarTone(container = Color(0xFF36281D), content = Color(0xFFE3C4A8))  // sandstone
)
