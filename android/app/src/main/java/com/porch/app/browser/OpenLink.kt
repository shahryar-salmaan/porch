package com.porch.app.browser

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.ui.platform.UriHandler
import com.porch.app.BuildConfig
import com.porch.app.MainActivity
import com.porch.app.ui.porchWebLink

/** Opens every link you tap in Porch: a Porch page in Porch, a link with its own app (YouTube, Maps) there, the rest in Porch's browser. */
class PorchUriHandler(private val context: Context) : UriHandler {
    override fun openUri(uri: String) = OpenLink.open(context, uri)
}

object OpenLink {
    fun open(context: Context, url: String) {
        val porch = porchWebLink(url, BuildConfig.SITE_URL)
        when {
            porch != null -> context.launch(Intent(Intent.ACTION_VIEW, Uri.parse(porch.appUri()), context, MainActivity::class.java))
            !BrowserLogic.isWeb(url) || !BrowserStore.load(context).openInPorch -> outside(context, url)
            openItsApp(context, url) -> Unit
            else -> inPorch(context, url)
        }
    }

    /** Porch's browser; null shows its start page. */
    fun inPorch(context: Context, url: String?) =
        context.launch(Intent(context, BrowserActivity::class.java).apply { if (url != null) data = Uri.parse(url) })

    /** The phone's own browser (or another app that opens such links). */
    fun outside(context: Context, url: String) = context.launch(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE))

    /** Android 11 and newer can say "only if an app that isn't a browser opens this". */
    private fun openItsApp(context: Context, url: String): Boolean {
        if (Build.VERSION.SDK_INT < 30) return false
        return try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER or Intent.FLAG_ACTIVITY_REQUIRE_DEFAULT))
            true
        } catch (_: ActivityNotFoundException) { false } catch (_: SecurityException) { false }
    }

    private fun Context.launch(i: Intent) {
        var c: Context? = this
        while (c is android.content.ContextWrapper && c !is android.app.Activity) c = c.baseContext
        if (c !is android.app.Activity) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(i)
    }
}
