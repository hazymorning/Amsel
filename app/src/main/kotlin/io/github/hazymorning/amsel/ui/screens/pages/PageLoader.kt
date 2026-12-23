package io.github.hazymorning.amsel.ui.screens.pages

import io.github.hazymorning.amsel.api.MaConnectionException
import io.github.hazymorning.amsel.api.MaException
import io.github.hazymorning.amsel.app.MessageController
import io.github.hazymorning.amsel.playback.failureText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/** Loads a page when asked, and again by itself once Amsel is back online after it could not connect. */
internal class PageLoader(
    private val scope: CoroutineScope,
    private val source: PageSource,
    private val loadPage: suspend PageLoad.() -> Unit,
) {
    private var job: Job? = null

    val loading: Boolean get() = job?.isActive == true

    fun load() {
        val first = job == null
        job?.cancel()
        job = scope.launch {
            val load = PageLoad(this, first)
            load.loadPage()
            if (load.failure is MaConnectionException) {
                source.connectedAgain()
                load()
            }
        }
    }
}

/** [first]: the page starts from what it showed last time. A reload keeps what stands on the page. */
internal class PageLoad(scope: CoroutineScope, val first: Boolean) : CoroutineScope by scope {
    var failure: MaException? = null
        private set

    fun <T> ask(call: suspend () -> T): Deferred<T?> = async {
        try {
            call()
        } catch (e: MaException) {
            failure = failure ?: e
            null
        }
    }
}

/** An empty page says itself that it could not load. */
internal fun MessageController.loadFailed(failure: MaException?, pageIsEmpty: Boolean, retry: () -> Unit) {
    if (failure != null && !pageIsEmpty) show(failureText(failure), retry = retry)
}
