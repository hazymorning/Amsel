package io.github.hazymorning.amsel.widget

import io.github.hazymorning.amsel.api.RepeatMode
import io.github.hazymorning.amsel.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf

internal class FakeWidgetSource : WidgetSource {
    var refreshes = 0

    override val content = MutableStateFlow<WidgetContent?>(WidgetSample.music.copy(art = null, artLarge = null))

    override fun contentOf(speaker: String) = flowOf(WidgetSample.idle)

    override val failures = emptyFlow<SpeakerFailure>()

    override var connected = false

    override val themeMode = ThemeMode.System

    override suspend fun refreshSpeakers() = refreshes++ == 0

    override suspend fun lastStarted() = null

    override fun transport(speaker: String?): WidgetTransport = NoTransport
}

private object NoTransport : WidgetTransport {
    override fun wake() = Unit

    override suspend fun play() = Unit

    override suspend fun pause() = Unit

    override suspend fun next() = Unit

    override suspend fun previous() = Unit

    override suspend fun play(item: WidgetItem) = Unit
}

internal object NoWidgetActions : WidgetActions {
    override fun volumeLimit() = 0

    override fun volumeStep(level: Int) = serverStep(level)

    override suspend fun nudge(speakerId: String, up: Boolean, shown: Int) = Unit

    override suspend fun volume(speakerId: String, level: Int) = Unit

    override fun phoneVolume(up: Boolean) = Unit

    override suspend fun shuffle(speakerId: String, on: Boolean) = Unit

    override suspend fun repeat(speakerId: String, mode: RepeatMode) = Unit

    override fun favourite(uri: String, on: Boolean) = Unit
}

internal class Plans : WidgetRefreshScheduler {
    var periodic = 0
    var cancelled = 0
    var once = 0

    override fun schedulePeriodic() {
        periodic++
    }

    override fun scheduleOnce() {
        once++
    }

    override fun cancelAll() {
        cancelled++
    }
}

internal object NoWidgetSetupActions : WidgetSetupActions {
    override fun remove(place: Int) = Unit

    override fun reorder(places: List<Int>) = Unit

    override fun showWords(on: Boolean) = Unit

    override fun moveWords(position: WidgetWordsPosition) = Unit
}
