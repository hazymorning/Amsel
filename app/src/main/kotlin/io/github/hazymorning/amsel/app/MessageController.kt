package io.github.hazymorning.amsel.app

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import io.github.hazymorning.amsel.R
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class MessageAction(@StringRes val label: Int, val run: () -> Unit)

class Message(@StringRes val text: Int, val arg: String?, val action: MessageAction?) {
    val retry: (() -> Unit)? get() = action?.takeIf { it.label == R.string.retry }?.run
}

/**
 * Only while the app is in front: unread messages go when it leaves, or they would show hours later with a Retry
 * replaying an old command.
 */
class MessageController(private val inFront: StateFlow<Boolean>) {
    private val _pending = MutableStateFlow<List<Message>>(emptyList())

    val pending: StateFlow<List<Message>> = _pending.asStateFlow()

    fun show(@StringRes text: Int, arg: String? = null, retry: (() -> Unit)? = null) =
        post(Message(text, arg, retry?.let { MessageAction(R.string.retry, it) }))

    fun showUndo(@StringRes text: Int, arg: String? = null, undo: () -> Unit): Message =
        Message(text, arg, MessageAction(R.string.undo, undo)).also(::post)

    fun post(message: Message) = synchronized(this) {
        if (inFront.value) _pending.update { (it + message).takeLast(MAX_PENDING) }
    }

    fun seen(message: Message) = _pending.update { it - message }

    fun withdraw(retry: () -> Unit) = _pending.update { all -> all.filterNot { it.retry === retry } }

    fun dropUnread() = synchronized(this) { _pending.value = emptyList() }

    private companion object {
        const val MAX_PENDING = 4
    }
}

/** What cannot be stored, as with full storage, says so with [retry]. */
suspend fun MessageController.saving(retry: () -> Unit, undo: () -> Unit = {}, write: suspend () -> Unit) {
    try {
        write()
    } catch (_: IOException) {
        undo()
        show(R.string.settings_save_failed, retry = retry)
    }
}

internal fun ViewModel.retryWhileOpen(messages: MessageController, retry: () -> Unit): () -> Unit =
    retry.also { addCloseable { messages.withdraw(it) } }
