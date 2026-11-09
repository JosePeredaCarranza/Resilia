package com.resilia.app.ui.login

import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val DESIGN_WIDTH = 412f
private const val DESIGN_HEIGHT = 917f
private const val LINE_HEIGHT_RATIO = 1.12f

internal class LoginLayout(width: Dp) {
    private val scale = width.value / DESIGN_WIDTH

    val height = dp(DESIGN_HEIGHT)

    fun at(x: Float, y: Float, width: Float, height: Float): Modifier =
        Modifier.offset(dp(x), dp(y)).size(dp(width), dp(height))

    fun dp(value: Float): Dp = (value * scale).dp

    fun sp(value: Float): TextUnit = (value * scale).sp
}

@Composable
internal fun LoginText(
    text: String,
    fontSize: Float,
    weight: FontWeight,
    color: Color,
    layout: LoginLayout,
    modifier: Modifier = Modifier,
    align: TextAlign = TextAlign.Start,
) {
    Text(
        text = text,
        modifier = modifier,
        style = TextStyle(
            fontSize = layout.sp(fontSize),
            lineHeight = layout.sp(fontSize * LINE_HEIGHT_RATIO),
            fontWeight = weight,
            color = color,
            textAlign = align,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
        ),
    )
}
