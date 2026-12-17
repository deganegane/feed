package hr.deganegane.feed.data

import android.app.SearchManager
import android.content.Context
import android.content.Intent

/** Intenti za Googleovu aplikaciju, s rezervom ako nije instalirana. */
object Google {
    private const val PKG = "com.google.android.googlequicksearchbox"

    private fun pick(ctx: Context, intent: Intent, fallback: Intent): Intent {
        val withPkg = Intent(intent).setPackage(PKG)
        val target = if (withPkg.resolveActivity(ctx.packageManager) != null) withPkg else fallback
        return target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }

    fun search(ctx: Context): Intent = pick(
        ctx,
        Intent("android.search.action.GLOBAL_SEARCH"),
        Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, ""),
    )

    fun voice(ctx: Context): Intent = pick(
        ctx,
        Intent("android.speech.action.WEB_SEARCH"),
        Intent(Intent.ACTION_VOICE_COMMAND),
    )

    fun query(ctx: Context, q: String): Intent = pick(
        ctx,
        Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q),
        Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q),
    )

    fun start(ctx: Context, intent: Intent) {
        try { ctx.startActivity(intent) } catch (_: Exception) {}
    }
}
