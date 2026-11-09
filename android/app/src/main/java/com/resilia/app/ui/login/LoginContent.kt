package com.resilia.app.ui.login

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.resilia.app.R
import com.resilia.app.ui.components.SvgImage
import com.resilia.app.ui.theme.ResiliaColors

@Composable
internal fun LoginHeader(layout: LoginLayout) {
    SvgImage(R.raw.login_corner_top, layout.at(0f, 0f, 125f, 92.3f))
    SvgImage(R.raw.login_corner_bottom, layout.at(325f, 783f, 87f, 134f))

    SvgImage(R.raw.login_logo, layout.at(108.5f, 51f, 72f, 72f))
    LoginText(
        "RESILIA", 29f, FontWeight.Medium, ResiliaColors.BrandText, layout,
        layout.at(196.5f, 78f, 140f, 42f),
    )
    LoginText(
        "Conectados incluso", 24f, FontWeight.Medium, ResiliaColors.TextPrimary, layout,
        layout.at(73.5f, 117f, 263f, 30f), TextAlign.Center,
    )
    LoginText(
        "sin internet", 24f, FontWeight.Medium, ResiliaColors.Accent, layout,
        layout.at(73.5f, 146f, 263f, 30f), TextAlign.Center,
    )
    SvgImage(R.raw.login_line_left, layout.at(7f, 164f, 125f, 1f))
    SvgImage(R.raw.login_line_right, layout.at(279.5f, 164f, 125f, 1f))
    LoginText(
        "Comunicación y coordinación de emergencias en la Ciudad Universitaria de la UNMSM",
        12f, FontWeight.ExtraLight, ResiliaColors.TextPrimary, layout,
        layout.at(55.5f, 181f, 312f, 47f), TextAlign.Center,
    )
    Image(
        painter = painterResource(R.drawable.login_illustration),
        contentDescription = null,
        modifier = layout.at(35.5f, 192f, 345f, 331f).clip(RoundedCornerShape(0.dp)),
        contentScale = ContentScale.Crop,
        alignment = Alignment.TopCenter,
    )
}

@Composable
internal fun LoginHighlights(layout: LoginLayout) {
    SvgImage(R.raw.login_sos, layout.at(78f, 517f, 38f, 38f))
    SvgImage(R.raw.login_p2p, layout.at(189f, 521f, 34f, 34f))
    SvgImage(R.raw.login_pin, layout.at(289f, 516f, 39f, 39f))
    SvgImage(R.raw.login_feature_divider, layout.at(117.5f, 551.5f, 72f, 1f).rotate(90f))
    SvgImage(R.raw.login_feature_divider, layout.at(221.5f, 551.5f, 72f, 1f).rotate(90f))
    LoginText(
        "Alertas SOS", 12f, FontWeight.Bold, ResiliaColors.TextPrimary, layout,
        layout.at(43f, 564f, 108f, 24f), TextAlign.Center,
    )
    LoginText(
        "Red P2P", 12f, FontWeight.Bold, ResiliaColors.TextPrimary, layout,
        layout.at(152f, 564f, 108f, 24f), TextAlign.Center,
    )
    LoginText(
        "Reportes de\nincidentes", 12f, FontWeight.Bold, ResiliaColors.TextPrimary, layout,
        layout.at(254f, 561f, 108f, 31f), TextAlign.Center,
    )
}

@Composable
internal fun LoginAlternatives(layout: LoginLayout) {
    SvgImage(R.raw.login_divider, layout.at(22f, 793f, 128f, 1f))
    SvgImage(R.raw.login_divider, layout.at(263f, 793f, 128f, 1f))
    LoginText(
        "O inicia sesión con", 10f, FontWeight.Bold, ResiliaColors.TextSecondary, layout,
        layout.at(151f, 786f, 110f, 16f), TextAlign.Center,
    )

    val shape = RoundedCornerShape(layout.dp(15f))
    Box(
        layout.at(43f, 813f, 326f, 43f)
            .clip(shape)
            .background(ResiliaColors.Surface)
            .border(layout.dp(1f), ResiliaColors.Outline, shape)
    )
    Image(
        painter = painterResource(R.drawable.login_google),
        contentDescription = null,
        modifier = layout.at(61f, 822f, 26f, 26f),
    )
    Box(layout.at(43f, 813f, 326f, 43f), contentAlignment = Alignment.Center) {
        LoginText("Continuar con Google", 12f, FontWeight.Bold, ResiliaColors.OnSurface, layout)
    }
}
