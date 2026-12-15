package com.vexa.vpn.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Bg1 = Color(0xFF0B0B1A)
val Bg2 = Color(0xFF1A1033)
val Purple = Color(0xFF8B5CF6)
val Blue = Color(0xFF3B82F6)
val Green1 = Color(0xFF34D399)
val Green2 = Color(0xFF10B981)
val Amber1 = Color(0xFFFBBF24)
val Amber2 = Color(0xFFF59E0B)
val Pink = Color(0xFFEC4899)
val Red = Color(0xFFF87171)
val Teal = Color(0xFF2DD4BF)

@Composable
fun VexaTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = darkColorScheme(primary = Purple, background = Bg1, surface = Bg2), content = content)
}
