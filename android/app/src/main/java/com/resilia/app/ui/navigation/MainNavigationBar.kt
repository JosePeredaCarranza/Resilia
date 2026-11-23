package com.resilia.app.ui.navigation

import androidx.annotation.RawRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.resilia.app.R
import com.resilia.app.ui.components.AppText
import com.resilia.app.ui.components.SvgImage
import com.resilia.app.ui.theme.ResiliaColors

private val navigationFont = FontFamily(Font(R.font.inter))

@Composable
internal fun MainNavigationBar(
    selected: MainDestination,
    onSelect: (MainDestination) -> Unit,
    onSos: (() -> Unit)?,
    accountStyle: Boolean = false,
) {
    val colors = ResiliaColors
    Box(Modifier.fillMaxWidth().height((if (accountStyle) 87.dp else 108.dp) + WindowInsets.navigationBars.asPaddingValues()
        .calculateBottomPadding())) {
        Column(Modifier.matchParentSize().padding(top = if (accountStyle) 18.dp else 27.dp).background(Brush.linearGradient(
            if (accountStyle) listOf(Color(0xFF1B2C38), Color(0xFF24333F), Color(0xFF182A37))
            else listOf(colors.NavStart, colors.NavMiddle, colors.NavEnd),
        ))) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.NavBorder))
            Row(Modifier.fillMaxWidth().selectableGroup()
                .padding(start = 52.dp, end = 52.dp, top = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween) {
                NavigationItem("Inicio", if (accountStyle) R.raw.account_nav_home else if (selected == MainDestination.HOME)
                    R.raw.nav_home_selected else R.raw.nav_home,
                    selected == MainDestination.HOME, accountStyle) { onSelect(MainDestination.HOME) }
                Spacer(Modifier.width(50.dp))
                NavigationItem("Perfil", if (accountStyle) R.raw.account_nav_profile else if (selected == MainDestination.PROFILE)
                    R.raw.nav_profile_selected else R.raw.nav_profile,
                    selected == MainDestination.PROFILE, accountStyle) { onSelect(MainDestination.PROFILE) }
            }
        }
        Column(Modifier.align(Alignment.TopCenter)
            .clickable(enabled = onSos != null, role = Role.Button) { onSos?.invoke() },
            horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.testTag("main-sos-circle").size(65.dp).background(colors.Sos, CircleShape), Alignment.Center) {
                SvgImage(if (accountStyle) R.raw.account_nav_sos else R.raw.nav_sos, Modifier.size(34.dp))
            }
            Spacer(Modifier.height(if (accountStyle) 4.dp else 9.dp))
            AppText("SOS", 12.5f, color = colors.NavLabel, fontFamily = navigationFont)
        }
    }
}

@Composable
private fun NavigationItem(label: String, @RawRes icon: Int, selected: Boolean, accountStyle: Boolean, onClick: () -> Unit) {
    Column(Modifier.width(50.dp).selectable(selected = selected, role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally) {
        SvgImage(icon, if (accountStyle) Modifier.size(25.dp) else Modifier.size(29.dp, 31.dp))
        Spacer(Modifier.height(5.dp))
        AppText(label, 12.5f, color = if (selected) ResiliaColors.NavSelected
            else ResiliaColors.NavLabel, fontFamily = navigationFont)
    }
}
