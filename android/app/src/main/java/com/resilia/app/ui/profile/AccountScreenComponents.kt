package com.resilia.app.ui.profile

import androidx.annotation.RawRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.BorderStroke
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.resilia.app.R
import com.resilia.app.ui.components.AppText
import com.resilia.app.ui.components.SvgImage
import com.resilia.app.ui.theme.LocalResiliaDark
import com.resilia.app.ui.theme.ResiliaColors

internal val accountAccent = Color(0xFF4FE4D4)
internal val accountInk = Color(0xFF092B38)
internal val accountOutline: Color
    @Composable get() = if (LocalResiliaDark.current) Color(0xFF354954) else ResiliaColors.CardOutline
internal val accountHighlight: Color
    @Composable get() = if (LocalResiliaDark.current) accountAccent else Color(0xFF0B6667)

@Composable
internal fun AccountScreen(
    title: String,
    section: String,
    description: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val background = ResiliaColors.AccountBackground
    val dark = LocalResiliaDark.current
    val brush = Brush.radialGradient(
        if (dark) listOf(Color(0xFF092333), Color(0xFF061A28), background)
        else listOf(background, background),
    )
    Column(modifier.fillMaxSize().background(brush)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 59.dp).padding(start = 10.dp, end = 20.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            IconButton(onBack, modifier = Modifier.semantics { contentDescription = "Volver" }) {
                SvgImage(R.raw.account_back, Modifier.size(26.dp),
                    colorFilter = if (dark) null else ColorFilter.tint(ResiliaColors.BrandText))
            }
            AppText(title, 20f, modifier = Modifier.weight(1f).semantics { heading() }, weight = FontWeight.Bold)
            SvgImage(R.raw.account_brand, Modifier.size(25.dp, 20.dp))
            AppText("RESILIA", 14f, weight = FontWeight.Bold)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(accountOutline))
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AppText(section, 10f, color = accountHighlight, weight = FontWeight.Bold)
            AppText(title, 28f, weight = FontWeight.Bold)
            AppText(description, 13f, color = ResiliaColors.Secondary)
            content()
        }
    }
}

@Composable
internal fun Modifier.accountPanel(outline: Color = accountOutline): Modifier {
    val shape = RoundedCornerShape(18.dp)
    val colors = if (LocalResiliaDark.current) listOf(Color(0xFF1D2D38), Color(0xFF182733))
        else listOf(ResiliaColors.Card, ResiliaColors.Card)
    return background(Brush.linearGradient(colors), shape).border(1.dp, outline, shape)
}

@Composable
internal fun AccountButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    outlined: Boolean = false,
    @RawRes icon: Int? = null,
) {
    val shape = RoundedCornerShape(12.dp)
    val labelColor = if (outlined) accountHighlight else accountInk
    val body: @Composable RowScope.() -> Unit = {
        if (icon != null) {
            SvgImage(icon, Modifier.size(19.dp))
            Spacer(Modifier.width(9.dp))
        }
        AppText(label, 13f, color = if (enabled) labelColor else ResiliaColors.Secondary, weight = FontWeight.Bold)
    }
    if (outlined) {
        OutlinedButton(onClick, modifier.heightIn(min = 48.dp), enabled = enabled, shape = shape,
            border = BorderStroke(1.dp, if (enabled) accountHighlight else accountOutline),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp), content = body)
    } else {
        Button(onClick, modifier.heightIn(min = 48.dp), enabled = enabled, shape = shape,
            colors = ButtonDefaults.buttonColors(containerColor = accountAccent,
                disabledContainerColor = accountOutline),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp), content = body)
    }
}

@Composable
internal fun AccountInfo(@RawRes icon: Int, message: String, title: String? = null) {
    Row(Modifier.fillMaxWidth().accountPanel().padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SvgImage(icon, Modifier.size(if (title == null) 18.dp else 20.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            if (title != null) AppText(title, 13f, weight = FontWeight.Bold)
            AppText(message, 11f, color = ResiliaColors.Secondary)
        }
    }
}
