package hr.deganegane.feed.widget

import android.app.Activity
import android.os.Bundle
import hr.deganegane.feed.data.Links

/** Prima dodir s widgeta i otvara članak u pregledniku. */
class OpenLinkActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent.getStringExtra(EXTRA_URL)?.let { Links.open(this, it) }
        finish()
    }

    companion object {
        const val EXTRA_URL = "url"
    }
}
