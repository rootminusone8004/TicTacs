package com.rootminusone8004.tictacs.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.rootminusone8004.tictacs.game.Player

// Bazarnote's palette. Like Bazarnote, the app is always dark.
private val Orange = Color(0xFFE64A19)
private val LightOrange = Color(0xFFFF7043)
private val DarkBackground = Color(0xFF2C2C2C)
private val Card = Color(0xFF363636)
private val Raised = Color(0xFF454545)
private val Muted = Color(0xFFB5B5B5)

private val Colors = darkColorScheme(
    primary = Orange,
    onPrimary = Color.White,
    // Orange text and marks need the lighter shade to stay readable on dark grey.
    secondary = LightOrange,
    onSecondary = Color.Black,
    secondaryContainer = Orange,
    onSecondaryContainer = Color.White,
    background = DarkBackground,
    onBackground = Color.White,
    surface = DarkBackground,
    onSurface = Color.White,
    onSurfaceVariant = Muted,
    surfaceContainer = Card,
    surfaceContainerHigh = Card,
    surfaceContainerHighest = Raised,
    outline = Color(0xFF7A7A7A),
    outlineVariant = Color(0xFF5A5A5A),
)

private val RoundedShapes = Shapes(
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(10.dp),
    extraLarge = RoundedCornerShape(14.dp),
)

@Composable
fun TicTacsTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, shapes = RoundedShapes, content = content)
}

val Player.color: Color
    get() = if (this == Player.X) LightOrange else Color.White
