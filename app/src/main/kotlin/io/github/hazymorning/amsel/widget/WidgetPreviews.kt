package io.github.hazymorning.amsel.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.widget.RemoteViews
import io.github.hazymorning.amsel.data.SECOND_MS

/** Offered at most once an hour: see docs/API-NOTES.md, "Android and Media3". */
internal class WidgetPreviews(
    private val context: Context,
    private val draw: suspend (WidgetKind, WidgetContent) -> RemoteViews,
) {
    private var offeredAt: Long? = null

    suspend fun offer(content: WidgetContent) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        if (!content.signedIn || content.title == null) return
        val now = SystemClock.elapsedRealtime()
        if (offeredAt?.let { now - it < EVERY_MS } == true) return
        offeredAt = now
        val manager = AppWidgetManager.getInstance(context)
        for ((provider, kind) in Providers) {
            val views = draw(kind, content.atRest())
            try {
                manager.setWidgetPreview(
                    ComponentName(context, provider),
                    AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN,
                    views,
                )
            } catch (e: RuntimeException) {
                // Refused: the picker keeps the preview it has.
            }
        }
    }

    private companion object {
        const val EVERY_MS = 60 * 60 * SECOND_MS
    }
}
