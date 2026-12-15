package com.beykus.beygram.ui.screens.chat

import androidx.compose.runtime.saveable.listSaver
import com.beykus.beygram.domain.model.ChatMessage
import com.beykus.beygram.domain.model.MessageTextEntity

/**
 * The user's edit is not owned by the loaded history window. Paging or deletion can remove the target row
 * while this state, including its formatting and caption budget, remains available for explicit cancellation.
 */
internal data class ChatMessageEditDraft(
    val chatId: Long,
    val messageId: Long,
    val isCaption: Boolean,
    val text: String,
    val entities: List<MessageTextEntity>,
) {
    fun matches(message: ChatMessage): Boolean = message.chatId == chatId && message.id == messageId

    fun canSave(target: ChatMessage?): Boolean = target != null && matches(target) &&
        text != target.text && (isCaption || text.isNotBlank())

    companion object {
        fun from(message: ChatMessage) = ChatMessageEditDraft(
            message.chatId, message.id, message.media != null, message.text, message.entities,
        )

        val Saver = listSaver<ChatMessageEditDraft?, Any>(
            save = { draft ->
                if (draft == null) emptyList()
                else listOf(draft.chatId, draft.messageId, draft.isCaption, draft.text, ArrayList(draft.entities))
            },
            restore = { saved ->
                val chatId = saved.getOrNull(0) as? Long
                val messageId = saved.getOrNull(1) as? Long
                val isCaption = saved.getOrNull(2) as? Boolean
                val text = saved.getOrNull(3) as? String
                if (chatId == null || messageId == null || isCaption == null || text == null) null
                else ChatMessageEditDraft(
                    chatId, messageId, isCaption, text,
                    (saved.getOrNull(4) as? List<*>)?.filterIsInstance<MessageTextEntity>().orEmpty(),
                )
            },
        )
    }
}
