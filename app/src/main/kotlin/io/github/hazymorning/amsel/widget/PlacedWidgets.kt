package io.github.hazymorning.amsel.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.util.SizeF
import android.widget.RemoteViews
import androidx.core.os.BundleCompat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

internal class PlacedWidgets(private val context: Context, private val store: WidgetStore) {
    private val manager = AppWidgetManager.getInstance(context)
    private val setups = MutableStateFlow<Map<Int, WidgetSetup>>(emptyMap())

    val fixedSpeakers: Flow<Set<String>> =
        setups.map { all -> all.values.mapNotNull { it.speaker }.toSet() }.distinctUntilChanged()

    fun ids(): List<Int> = Providers.keys.flatMap { manager.getAppWidgetIds(ComponentName(context, it)).asList() }

    fun kindOf(id: Int): WidgetKind {
        val provider = manager.getAppWidgetInfo(id)?.provider?.className
        return Providers.entries.firstOrNull { it.key.name == provider }?.value ?: WidgetKind.NowPlaying
    }

    fun sizes(id: Int): List<SizeF> {
        val start = listOf(kindOf(id).start)
        val options = manager.getAppWidgetOptions(id) ?: return start
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val listed = BundleCompat.getParcelableArrayList(
                options,
                AppWidgetManager.OPTION_APPWIDGET_SIZES,
                SizeF::class.java,
            )
            if (!listed.isNullOrEmpty()) return listed
        }
        val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).toFloat()
        val maxHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).toFloat()
        val maxWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH).toFloat()
        val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT).toFloat()
        if (minWidth <= 0f || maxHeight <= 0f) return start
        return listOf(SizeF(minWidth, maxHeight), SizeF(maxWidth, minHeight))
    }

    fun size(id: Int): SizeF = sizes(id).maxBy { it.height }

    fun any(style: WidgetStyle): Boolean = setups.value.values.any { it.style == style }

    suspend fun setup(id: Int): WidgetSetup = setups.value[id] ?: stored(id)

    suspend fun setUp(id: Int, setup: WidgetSetup) {
        store.setSetup(id, setup)
        setups.update { it + (id to setup) }
    }

    suspend fun load() {
        setups.value = ids().associateWith { stored(it) }
    }

    suspend fun forget(ids: Collection<Int>) {
        store.forget(ids)
        setups.update { it - ids.toSet() }
    }

    fun show(id: Int, views: RemoteViews) = try {
        manager.updateAppWidget(id, views)
    } catch (e: RuntimeException) {
        // The widget keeps what it showed.
    }

    private suspend fun stored(id: Int) = store.setup(id) ?: kindOf(id).setup
}
