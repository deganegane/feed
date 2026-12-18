package hr.deganegane.feed.widget

import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import hr.deganegane.feed.R
import hr.deganegane.feed.data.FeedItem
import hr.deganegane.feed.data.FeedRepository
import hr.deganegane.feed.data.ImageUtil
import hr.deganegane.feed.data.TimeFmt

class FeedWidgetService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = Factory(applicationContext)

    private class Factory(private val ctx: Context) : RemoteViewsFactory {
        private var items: List<FeedItem> = emptyList()

        override fun onCreate() {}
        override fun onDataSetChanged() {
            items = FeedRepository(ctx).load()
        }
        override fun onDestroy() {}
        override fun getCount(): Int = items.size

        override fun getViewAt(position: Int): RemoteViews {
            val v = RemoteViews(ctx.packageName, R.layout.widget_item)
            val item = items.getOrNull(position) ?: return v
            v.setTextViewText(R.id.title, item.title)
            v.setTextViewText(R.id.meta, "${item.source} · ${TimeFmt.ago(item.time)}")
            val bmp = item.imageFile?.let { ImageUtil.decode(it, 540, rgb565 = true) }
            if (bmp != null) {
                v.setImageViewBitmap(R.id.image, bmp)
                v.setViewVisibility(R.id.image, View.VISIBLE)
            } else {
                v.setViewVisibility(R.id.image, View.GONE)
            }
            val icon = item.icon?.let { ImageUtil.decode(it, 64, rgb565 = false) }
            if (icon != null) {
                v.setImageViewBitmap(R.id.icon, icon)
                v.setViewVisibility(R.id.icon, View.VISIBLE)
            } else {
                v.setViewVisibility(R.id.icon, View.GONE)
            }
            v.setOnClickFillInIntent(
                R.id.card,
                Intent().putExtra(OpenLinkActivity.EXTRA_URL, item.link),
            )
            return v
        }

        override fun getLoadingView(): RemoteViews? = null
        override fun getViewTypeCount(): Int = 1
        override fun getItemId(position: Int): Long = items.getOrNull(position)?.link?.hashCode()?.toLong() ?: position.toLong()
        override fun hasStableIds(): Boolean = true
    }
}
