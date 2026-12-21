package app.notchglow.service

/**
 * Chooses the identity used by per-contact notification rules.
 *
 * Group conversations are identified by their conversation title, not by the
 * individual author of the latest message. Private conversations keep using
 * the message sender so existing contact matching remains unchanged.
 */
internal object NotificationConversationName {
    fun resolve(
        isGroupConversation: Boolean,
        conversationTitle: String?,
        messageSender: String?,
        title: String?,
        titleBig: String?
    ): String? {
        fun String?.clean(): String? = this?.trim()?.takeIf { it.isNotEmpty() }

        return if (isGroupConversation) {
            sequenceOf(conversationTitle.clean(), title.clean(), titleBig.clean(), messageSender.clean())
                .firstOrNull { it != null }
        } else {
            sequenceOf(messageSender.clean(), title.clean(), titleBig.clean(), conversationTitle.clean())
                .firstOrNull { it != null }
        }
    }
}
