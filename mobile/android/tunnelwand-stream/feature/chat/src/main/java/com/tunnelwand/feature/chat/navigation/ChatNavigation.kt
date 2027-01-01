package com.tunnelwand.feature.chat.navigation

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable
import com.tunnelwand.feature.chat.ChatConversationScreen
import com.tunnelwand.feature.chat.ChatListScreen
import com.tunnelwand.navigation.ChatConversationRoute
import com.tunnelwand.navigation.ChatListRoute

fun NavGraphBuilder.chatGraph(navController: NavHostController) {
    composable<ChatListRoute> {
        ChatListScreen(
            onChatClick = { chatId ->
                navController.navigate(ChatConversationRoute(chatId))
            },
            onBack = { navController.popBackStack() },
        )
    }
    composable<ChatConversationRoute> {
        ChatConversationScreen(
            onBack = { navController.popBackStack() },
        )
    }
}
