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
    val BrandText: Color
        @Composable get() = if (LocalResiliaDark.current) Color(0xFFF4F4F4) else Color(0xFF132632)
    val OnSurface = Color(0xFFEAEAEA)

    val DarkBackground = Color(0xFF061520)
    val AccountBackground: Color
        @Composable get() = if (LocalResiliaDark.current) Color(0xFF041522) else AppBackground
    val AppBackground: Color
        @Composable get() = if (LocalResiliaDark.current) DarkBackground else Color(0xFFF1F6F8)
    val Card: Color
        @Composable get() = if (LocalResiliaDark.current) Color(0xFF1F2730) else Color.White
    val CardOutline: Color
        @Composable get() = if (LocalResiliaDark.current) Color(0xFF33404A) else Color(0xFFBACAD2)
    val HeroOutline: Color
        @Composable get() = if (LocalResiliaDark.current) Color(0xFF2C3A44) else CardOutline
    val Divider: Color
        @Composable get() = if (LocalResiliaDark.current) Color(0xFF1B2A35) else CardOutline
    val Muted: Color
        @Composable get() = if (LocalResiliaDark.current) Color(0xFF83879A) else Color(0xFF4C6370)
    val Secondary: Color
        @Composable get() = if (LocalResiliaDark.current) Color(0xFFA3ADB6) else Muted
    val Icon: Color
        @Composable get() = if (LocalResiliaDark.current) Color(0xFFD3DBE4) else BrandText
    val Danger = Color(0xFFFC4E4E)
    val Warning = Color(0xFFFFD900)
    val Success = Color(0xFF8AEA94)
    val SuccessSurface = Color(0xFF223828)
    val Support = Color(0xFF409DCA)
    val IncidentBackground: Color
        @Composable get() = if (LocalResiliaDark.current) Color(0xFF0E1A23) else AppBackground
    val IncidentHeader: Color
        @Composable get() = if (LocalResiliaDark.current) Color(0xFF19222B) else Card
    val IncidentCard: Color
        @Composable get() = if (LocalResiliaDark.current) Color(0xFF0C1F27) else Card
    val IncidentOutline: Color
        @Composable get() = if (LocalResiliaDark.current) Color(0xFF17313C) else CardOutline
    val IncidentSelected = Color(0xFF15333F)
    val IncidentMuted: Color
        @Composable get() = if (LocalResiliaDark.current) Color(0xFF83A4AF) else Muted
    val IncidentGoldStart = Color(0xFFDBAE00)
    val IncidentGoldEnd = Color(0xFF8C7009)
    val Sos = Color(0xFFFF302F)
    val NavStart = Color(0xFF1B2A36)
    val NavMiddle = Color(0xFF172633)
    val NavEnd = Color(0xFF1A2A36)
    val NavBorder = Color(0x12DAECF6)
    val NavSelected = Color(0xFF4CE1D3)
    val NavLabel = Color(0xFFB4C0CD)
    val NavProfileLabel = Color(0xFFA0ACB9)
}

internal object SosColors {
    val Background: Color
        @Composable get() = if (LocalResiliaDark.current) Color(0xFF0F161E) else ResiliaColors.AppBackground
    val Panel: Color
        @Composable get() = if (LocalResiliaDark.current) Color(0xFF1A232C) else ResiliaColors.Card
    val SelectedPanel: Color
        @Composable get() = if (LocalResiliaDark.current) Color(0xFF3A1D24) else Color(0xFFFFE9E7)
    val Border: Color
        @Composable get() = if (LocalResiliaDark.current) Color(0xFF2A3542) else ResiliaColors.CardOutline
    val MutedPanel: Color
        @Composable get() = if (LocalResiliaDark.current) Color(0xFF253240) else Color(0xFFE3EBF0)
    val Field: Color
        @Composable get() = if (LocalResiliaDark.current) Color(0xFF141C24) else ResiliaColors.Card
    val Text: Color @Composable get() = ResiliaColors.BrandText
    val Secondary: Color @Composable get() = ResiliaColors.Secondary
    val DangerText: Color
        @Composable get() = if (LocalResiliaDark.current) ResiliaColors.Danger else Color(0xFFB51420)
    val Focus: Color
        @Composable get() = if (LocalResiliaDark.current) ResiliaColors.Warning else Color(0xFF755800)
    val Primary = Color(0xFFC92A2A)
    val OnPrimary = Color.White
    val Success = Color(0xFF22C55E)
    val SuccessText: Color
        @Composable get() = if (LocalResiliaDark.current) Success else Color(0xFF126B35)
    val OnSuccess = Color(0xFF0F161E)
}
