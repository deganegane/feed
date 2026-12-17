package hr.deganegane.feed.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ImageUtil {
    fun decode(path: String, targetWidth: Int, rgb565: Boolean): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= targetWidth) sample *= 2
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply {
            inSampleSize = sample
            if (rgb565) inPreferredConfig = Bitmap.Config.RGB_565
        })
    } catch (e: Exception) {
        null
    }
}

object TimeFmt {
    private val hr = Locale.forLanguageTag("hr")

    fun ago(time: Long): String {
        val min = (System.currentTimeMillis() - time) / 60_000L
        return when {
            min < 1 -> "upravo"
            min < 60 -> "prije $min min"
            min < 24 * 60 -> "prije ${min / 60} h"
            min < 48 * 60 -> "jučer"
            else -> SimpleDateFormat("d. M.", hr).format(Date(time))
        }
    }

    fun today(): String = SimpleDateFormat("EEEE, d. MMMM", hr).format(Date())
        .replaceFirstChar { it.titlecase(hr) }

    fun clock(time: Long): String = SimpleDateFormat("HH:mm", hr).format(Date(time))
}

object Links {
    fun open(ctx: Context, url: String) {
        try {
            ctx.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
        }
    }
}
