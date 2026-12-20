package app.notchglow.service

import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationConversationNameTest {
    @Test
    fun groupUsesConversationTitleInsteadOfLatestMessageSender() {
        assertEquals(
            "Design Team",
            NotificationConversationName.resolve(
                isGroupConversation = true,
                conversationTitle = " Design Team ",
                messageSender = "Alex",
                title = "Alex",
                titleBig = null
            )
        )
    }

    @Test
    fun groupFallsBackToNotificationTitleWhenConversationTitleIsMissing() {
        assertEquals(
            "Design Team",
            NotificationConversationName.resolve(
                isGroupConversation = true,
                conversationTitle = null,
                messageSender = "Alex",
                title = "Design Team",
                titleBig = null
            )
        )
    }

    @Test
    fun privateConversationContinuesToUseMessageSender() {
        assertEquals(
            "Alex",
            NotificationConversationName.resolve(
                isGroupConversation = false,
                conversationTitle = null,
                messageSender = "Alex",
                title = "Design Team",
                titleBig = null
            )
        )
    }

    @Test
    fun missingMetadataReturnsNull() {
        assertEquals(
            null,
            NotificationConversationName.resolve(
                isGroupConversation = true,
                conversationTitle = null,
                messageSender = " ",
                title = null,
                titleBig = null
            )
        )
    }
}
