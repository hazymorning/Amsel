package io.github.hazymorning.amsel.widget

import android.content.Context
import android.os.SystemClock
import android.util.SizeF
import android.widget.RemoteViews
import coil3.ImageLoader
import io.github.hazymorning.amsel.R
import io.github.hazymorning.amsel.widget.WidgetStore.Companion.AMSELS
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

class WidgetController(
    private val context: Context,
    store: WidgetStore,
    images: ImageLoader,
    private val scope: CoroutineScope,
    private val source: WidgetSource,
    actions: WidgetActions,
    private val plan: WidgetRefreshScheduler,
) {
    internal val placed = PlacedWidgets(context, store)
    internal val contents = WidgetContents(store, source)
    internal val css = WidgetCssState(store, scope, { SystemTokens.of(context) }, ::restyle)

    private val render = WidgetRenderer(context, images)
    private val taps = WidgetTapHandler(context, StateButtonHandler(actions, SystemClock::elapsedRealtime), source)
    private val previews = WidgetPreviews(context) { kind, content -> sample(kind, content, widgetTheme()) }
    private val wallpaper = WallpaperColorsListener(context) { if (placed.any(WidgetStyle.Clear)) restyle() }
    private val palette = ConfigurationListener(context) { scope.launch { if (css.recoloured()) restyle() } }

    private var following: Job? = null
    private val drawing = Mutex()
    private val refreshing = Mutex()

    val views: WidgetViews get() = render.views

    @Synchronized
    fun follow() {
        if (following?.isActive == true || placed.ids().isEmpty()) return
        plan.schedulePeriodic()
        following = scope.launch {
            placed.load()
            launch {
                source.failures.collect { failure ->
                    contents.fail(failure.text) { shown ->
                        shown.values.firstOrNull { it.speakerId == failure.speakerId }
                    }
                }
            }
            contents.follow(placed.fixedSpeakers).collectLatest { all -> drawing.withLock { draw(all) } }
        }
        wallpaper.listen(true)
        palette.listen(true)
    }

    @Synchronized
    fun removed() {
        if (placed.ids().isNotEmpty()) return
        following?.cancel()
        following = null
        plan.cancelAll()
        wallpaper.listen(false)
        palette.listen(false)
    }

    suspend fun refresh() {
        if (placed.ids().isEmpty()) return plan.cancelAll()
        follow()
        if (source.connected || !refreshing.tryLock()) return
        try {
            source.refreshSpeakers()
            delay(PASS_ON_MS)
            withTimeoutOrNull(DRAWN_WITHIN_MS) {
                contents.shown.first { it != null }
                drawing.withLock { }
            }
        } finally {
            refreshing.unlock()
        }
    }

    fun refreshSoon() {
        plan.schedulePeriodic()
        if (!source.connected) plan.scheduleOnce()
    }

    suspend fun redraw(ids: IntArray) {
        placed.load()
        drawing.withLock {
            val last = contents.last()
            val theme = widgetTheme()
            for (id in ids) draw(id, last, theme)
        }
        follow()
    }

    fun restyle() {
        scope.launch { drawing.withLock { contents.shown.value?.let { draw(it) } } }
    }

    suspend fun setUp(id: Int, setup: WidgetSetup) {
        placed.setUp(id, setup)
        redraw(intArrayOf(id))
    }

    suspend fun forget(ids: IntArray) = placed.forget(ids.asList())

    /** On sign-out: nothing of the previous user's listening stays on disk or in memory. */
    suspend fun forgetContent() = drawing.withLock { forgetShown() }

    suspend fun tap(widgetId: Int, slot: Int, shownPlaying: Boolean) {
        val setup = placed.setup(widgetId)
        val button = setup.slots.getOrNull(slot) ?: return
        val speaker = setup.speaker ?: AMSELS
        if (button.button == WidgetButton.PlayPause) contents.expect(speaker, playing = !shownPlaying)
        follow()
        taps.tap(button, source.transport(setup.speaker), shownPlaying, { contents.last()[speaker] }) { text ->
            contents.fail(text) { it[speaker] }
        }
    }

    suspend fun picture(id: Int, setup: WidgetSetup, content: WidgetContent, size: SizeF): RemoteViews =
        render.draw(id, placed.kindOf(id), setup, asPlaying(content), listOf(size), widgetTheme(), taps = false)

    internal suspend fun restingAndPlaying(sheet: WidgetCss): List<RemoteViews> {
        val theme = WidgetTheme(source.themeMode, sheet)
        return listOf(WidgetContent(), asPlaying(WidgetContent())).map { sample(WidgetKind.NowPlaying, it, theme) }
    }

    private suspend fun sample(kind: WidgetKind, content: WidgetContent, theme: WidgetTheme) =
        render.draw(0, kind, kind.setup, content, listOf(kind.start), theme, taps = false)

    private fun asPlaying(content: WidgetContent) = content.asPlaying(context.getString(R.string.player_not_playing))

    private suspend fun widgetTheme() = WidgetTheme(source.themeMode, css.current())

    private suspend fun draw(all: Map<String, WidgetContent>) {
        val theme = widgetTheme()
        contents.show(all)
        for (id in placed.ids()) draw(id, all, theme)
        val amsels = all.getValue(AMSELS)
        scope.launch { previews.offer(amsels) }
        if (amsels.signedIn) contents.keep(all) else forgetShown()
    }

    private suspend fun draw(id: Int, all: Map<String, WidgetContent>, theme: WidgetTheme) {
        val setup = placed.setup(id)
        val content = all[setup.speaker ?: AMSELS] ?: all[AMSELS] ?: WidgetContent()
        val nowPlaying = content.opensNowPlaying(followsAmsel = setup.speaker == null, all[AMSELS]?.speakerId)
        val sizes = placed.sizes(id)
        placed.show(id, render.draw(id, placed.kindOf(id), setup, content, sizes, theme, nowPlaying = nowPlaying))
    }

    private suspend fun forgetShown() {
        contents.forget()
        render.forget()
    }

    private companion object {
        const val PASS_ON_MS = 300L

        const val DRAWN_WITHIN_MS = 10_000L
    }
}
