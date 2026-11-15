package com.resilia.app.ui

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.resilia.app.data.auth.AuthUser
import com.resilia.app.ui.navigation.MainActions
import com.resilia.app.ui.profile.ProfileScreen
import com.resilia.app.ui.theme.RESILIATheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ProfileLogoutTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun profileOffersTheVoluntaryLogoutAction() {
        var logouts = 0
        compose.setContent {
            RESILIATheme {
                ProfileScreen(AuthUser("cuenta-fixture", "usuario-fixture", "UNIVERSITY_USER"), null,
                    MainActions(onLogout = { logouts++ }))
            }
        }

        compose.onNodeWithText("Cerrar sesión").performScrollTo().performClick()

        assertEquals(1, logouts)
    }
}
