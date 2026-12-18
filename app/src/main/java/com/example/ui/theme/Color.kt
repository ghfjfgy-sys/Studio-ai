package com.example.ui.theme

import androidx.compose.ui.graphics.Color

val StudioCobalt = Color(0xFF1A73E8)
val StudioCobaltLight = Color(0xFF8AB4F8)
val StudioCyan = Color(0xFF00B8D9)
val StudioIndigo = Color(0xFF5E5CE6)
val StudioEmerald = Color(0xFF00897B)

val DarkBackground = Color(0xFF0B101B)
val DarkSurface = Color(0xFF111827)
val DarkSurfaceVariant = Color(0xFF1A2336)
val DarkOutline = Color(0xFF2B374F)
val DarkOnSurface = Color(0xFFEFF4FF)
val DarkOnSurfaceVariant = Color(0xFFA6B4CC)

val LightBackground = Color(0xFFF6F8FC)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceVariant = Color(0xFFE9EFF8)
val LightOutline = Color(0xFFD0DAE8)
val LightOnSurface = Color(0xFF0F172A)
val LightOnSurfaceVariant = Color(0xFF475569)

fun parseAccentColor(hex: String, fallback: Color = StudioCobalt): Color {
    return try {
        Color(android.graphics.Color.parseColor(hex))
    } catch (_: Exception) {
        fallback
    }
}
