package com.resilia.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import com.resilia.app.R

val Purple80 = Color(0xFFD0BCFF)
val PurpleGrey80 = Color(0xFFCCC2DC)
val Pink80 = Color(0xFFEFB8C8)

val Purple40 = Color(0xFF6650a4)
val PurpleGrey40 = Color(0xFF625b71)
val Pink40 = Color(0xFF7D5260)

internal object ResiliaColors {
    val Background: Color
        @Composable get() = colorResource(R.color.resilia_background)
    val Surface = Color(0xFF172935)
    val Outline = Color(0xFF849492)
    val Accent = Color(0xFF56E8D5)
    val OnAccent = Color.Black
    val TextPrimary = Color.White
    val TextSecondary = Color(0xFFD0D0D0)
    val BrandText = Color(0xFFF4F4F4)
    val OnSurface = Color(0xFFEAEAEA)

    val AppBackground = Color(0xFF061520)
    val Card = Color(0xFF1F2730)
    val CardOutline = Color(0xFF33404A)
    val HeroOutline = Color(0xFF2C3A44)
    val Divider = Color(0xFF1B2A35)
    val Muted = Color(0xFF83879A)
    val Secondary = Color(0xFFA3ADB6)
    val Icon = Color(0xFFD3DBE4)
    val Danger = Color(0xFFFC4E4E)
    val Warning = Color(0xFFFFD900)
    val Success = Color(0xFF8AEA94)
    val SuccessSurface = Color(0xFF223828)
    val Sos = Color(0xFFFF302F)
    val NavStart = Color(0xFF1B2A36)
    val NavMiddle = Color(0xFF172633)
    val NavEnd = Color(0xFF1A2A36)
    val NavBorder = Color(0x12DAECF6)
    val NavSelected = Color(0xFF4CE1D3)
    val NavLabel = Color(0xFFB4C0CD)
    val NavProfileLabel = Color(0xFFA0ACB9)
}
