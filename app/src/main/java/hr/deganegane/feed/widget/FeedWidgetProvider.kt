package hr.deganegane.feed.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews
import hr.deganegane.feed.R
import hr.deganegane.feed.data.FeedRepository
import hr.deganegane.feed.data.Google
import hr.deganegane.feed.data.Prefs
import hr.deganegane.feed.data.TimeFmt
import hr.deganegane.feed.ui.MainActivity
import hr.deganegane.feed.work.RefreshWorker

class FeedWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        ids.forEach { mgr.updateAppWidget(it, build(ctx, it)) }
        mgr.notifyAppWidgetViewDataChanged(ids, R.id.list)
        RefreshWorker.schedule(ctx)
        if (FeedRepository(ctx).load().isEmpty()) RefreshWorker.now(ctx)
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        if (intent.action == ACTION_REFRESH) {
            showStatus(ctx, "Osvježavam…")
            RefreshWorker.now(ctx)
        }
    }

    companion object {
        const val ACTION_REFRESH = "hr.deganegane.feed.REFRESH"

        private fun subtitle(ctx: Context): String {
            val prefs = Prefs(ctx)
            val last = prefs.lastUpdate
            val updated = if (last > 0) "Ažurirano ${TimeFmt.clock(last)}" else ""
            return if (prefs.headerStyle == 3) {
                if (last > 0) "${TimeFmt.today()} · ${TimeFmt.clock(last)}" else TimeFmt.today()
            } else {
                updated
            }
        }

        /** Vlastiti naslov ako je odabran, inače datum (pozdrav bi na widgetu zastario). */
        private fun heading(ctx: Context): String {
            val prefs = Prefs(ctx)
            return if (prefs.headerStyle == 3) prefs.headerText.ifBlank { "Danas" } else TimeFmt.today()
        }

        fun build(ctx: Context, widgetId: Int): RemoteViews {
            val v = RemoteViews(ctx.packageName, R.layout.widget_feed)

            val svc = Intent(ctx, FeedWidgetService::class.java).apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            }
            svc.data = Uri.parse(svc.toUri(Intent.URI_INTENT_SCHEME))
            @Suppress("DEPRECATION")
            v.setRemoteAdapter(R.id.list, svc)
            v.setEmptyView(R.id.list, R.id.empty)

            val template = PendingIntent.getActivity(
                ctx, 1,
                Intent(ctx, OpenLinkActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            v.setPendingIntentTemplate(R.id.list, template)

            val refresh = PendingIntent.getBroadcast(
                ctx, 2,
                Intent(ctx, FeedWidgetProvider::class.java).setAction(ACTION_REFRESH),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            v.setOnClickPendingIntent(R.id.btn_refresh, refresh)

            val open = PendingIntent.getActivity(
                ctx, 3,
                Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            v.setOnClickPendingIntent(R.id.btn_open, open)
            v.setOnClickPendingIntent(R.id.header, open)

            v.setTextViewText(R.id.subtitle, subtitle(ctx))
            v.setTextViewText(R.id.heading, heading(ctx))

            val prefs = Prefs(ctx)
            when (prefs.widgetStyle) {
                1 -> {
                    v.setInt(R.id.root, "setBackgroundResource", R.drawable.widget_bg_clear)
                    val white = 0xFFFFFFFF.toInt()
                    v.setTextColor(R.id.heading, white)
                    v.setTextColor(R.id.subtitle, 0xDDFFFFFF.toInt())
                    v.setTextColor(R.id.weather, white)
                    v.setTextColor(R.id.empty, white)
                }
                else -> {
                    v.setInt(
                        R.id.root, "setBackgroundResource",
                        if (prefs.widgetStyle == 2) R.drawable.widget_bg_flat else R.drawable.widget_bg,
                    )
                    v.setColorStateList(R.id.heading, "setTextColor", R.color.w_on_surface)
                    v.setColorStateList(R.id.subtitle, "setTextColor", R.color.w_on_surface_variant)
                    v.setColorStateList(R.id.weather, "setTextColor", R.color.w_on_surface)
                    v.setColorStateList(R.id.empty, "setTextColor", R.color.w_on_surface_variant)
                }
            }
            v.setTextViewText(R.id.weather, prefs.weatherText() ?: "")
            v.setOnClickPendingIntent(R.id.weather, activity(ctx, 4, Google.query(ctx, "vrijeme ${prefs.city}")))
            v.setOnClickPendingIntent(R.id.search, activity(ctx, 5, Google.search(ctx)))
            v.setOnClickPendingIntent(R.id.btn_mic, activity(ctx, 6, Google.voice(ctx)))
            return v
        }

        private fun activity(ctx: Context, code: Int, intent: Intent): PendingIntent =
            PendingIntent.getActivity(
                ctx, code, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        private fun ids(ctx: Context): IntArray =
            AppWidgetManager.getInstance(ctx)
                .getAppWidgetIds(ComponentName(ctx, FeedWidgetProvider::class.java))

        fun updateAll(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = ids(ctx)
            if (ids.isEmpty()) return
            ids.forEach { mgr.updateAppWidget(it, build(ctx, it)) }
            mgr.notifyAppWidgetViewDataChanged(ids, R.id.list)
        }

        private fun showStatus(ctx: Context, text: String) {
            val ids = ids(ctx)
            if (ids.isEmpty()) return
            val v = RemoteViews(ctx.packageName, R.layout.widget_feed)
            v.setTextViewText(R.id.subtitle, text)
            AppWidgetManager.getInstance(ctx).partiallyUpdateAppWidget(ids, v)
        }
    }
}
