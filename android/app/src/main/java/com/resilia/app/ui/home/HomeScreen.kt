package com.resilia.app.ui.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.resilia.app.ui.components.AppText
import com.resilia.app.ui.navigation.MainActions
import com.resilia.app.ui.theme.ResiliaColors

@Composable
fun HomeScreen(
    state: HomeUiState,
    selectedTab: HomeTab,
    onTabChange: (HomeTab) -> Unit,
    onRetry: () -> Unit,
    actions: MainActions,
) {
    Column {
        ConnectionBanner(state.connection)
        key(selectedTab) {
            LazyColumn(
                state = rememberLazyListState(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(17.dp),
            ) {
                item("actions") { HomeActions(actions) }
                item("tabs") {
                    Box(Modifier.padding(top = 7.dp, bottom = 11.dp)) {
                        HomeTabs(selectedTab, onTabChange)
                    }
                }
                item("heading") { AppText(selectedTab.heading, 11f, color = ResiliaColors.Muted) }
                if (state.isLoading) {
                    item("loading") {
                        Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) {
                            CircularProgressIndicator(Modifier.size(24.dp), color = ResiliaColors.Accent)
                        }
                    }
                } else if (state.hasLoadError) {
                    item("error") {
                        Column {
                            AppText("No se pudieron cargar los mensajes", 13f)
                            TextButton(onClick = onRetry) { AppText("Reintentar", 13f, color = ResiliaColors.Accent) }
                        }
                    }
                } else {
                    val messages = state.messages.forTab(selectedTab)
                    if (selectedTab == HomeTab.NOTICES && messages.isNotEmpty()) {
                        item("notice-status") { SavedNoticesBanner(state.connection.isOnline, messages.all { it.isVerified }) }
                    }
                    items(messages, key = { it.id }) { message ->
                        val onClick = actions.onMessageDetail?.takeIf { message.canOpenDetails }
                            ?.let { open -> { open(message.id) } }
                        if (selectedTab == HomeTab.NOTICES) NoticeCard(message, onClick)
                        else MessageCard(message, onClick)
                    }
                }
            }
        }
    }
}
