package com.ryanthink.closbotkt.feature.chat

enum class ChatSender {
    USER,
    ASSISTANT,
}

data class ChatMessage(val text: String, val sender: ChatSender)

/** What went wrong with the last request, so the screen can say something useful about it. */
enum class ChatError {
    /** The request failed for any reason the user can only retry. */
    SOMETHING_WENT_WRONG,

    /** The menu photo was read but no wines could be found on it. A clearer photo may help. */
    NO_WINES_ON_MENU,

    WINE_BOTTLE_NOT_READ
}

data class ChatUiState(
    val messages: List<ChatMessage> = emptyList(),
    val isWaiting: Boolean = false,
    /** The last request's failure, or null if it worked or nothing has been asked yet. */
    val error: ChatError? = null,
    /** Mirrors the stored setting, so the switch on screen always shows what the assistant will do. */
    val burgundyFocus: Boolean = true,
)
