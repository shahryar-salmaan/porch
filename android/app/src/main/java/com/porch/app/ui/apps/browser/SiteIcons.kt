package com.porch.app.ui.apps.browser

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The little pictures of sites, for the start page and lists. A page brings its own when it is opened; none is ever asked
 * for on its own, so no site (and nobody else) learns what stands in someone's bookmarks. Kept in a folder of this phone,
 * under scrambled names, and never from private tabs.
 */
internal class SiteIcons(private val folder: File, private val scope: CoroutineScope) {
    /** A site that has none stands here with null, so its file is looked for only once. */
    private val known = mutableStateMapOf<String, ImageBitmap?>()
    fun shown(site: String): ImageBitmap? = known[site]

    suspend fun look(site: String) {
        if (site.isEmpty() || site in known) return
        val found = withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(place(site).path) }.getOrNull() }
        if (site !in known) known[site] = found?.asImageBitmap()
    }

    fun keep(site: String, icon: Bitmap) {
        if (site.isEmpty() || icon.width < 12 || icon.height < 12 || icon.isRecycled) return
        // a page can send several; a smaller one never takes a better one's place
        val size = minOf(maxOf(icon.width, icon.height), MOST)
        if ((known[site]?.width ?: 0) > size) return
        val small = runCatching { Bitmap.createScaledBitmap(icon, size, size, true).copy(Bitmap.Config.ARGB_8888, false) }.getOrNull() ?: return
        known[site] = small.asImageBitmap()
        scope.launch { runCatching { folder.mkdirs(); place(site).outputStream().use { small.compress(Bitmap.CompressFormat.PNG, 100, it) } } }
    }

    /** After clearing history: only those of sites that still stand somewhere. */
    fun only(sites: Set<String>) {
        known.keys.filter { it !in sites }.forEach(known::remove)
        val names = sites.map { place(it).name }.toSet()
        scope.launch { folder.listFiles()?.filter { it.name !in names }?.forEach { it.delete() } }
    }
    fun clear() { known.clear(); scope.launch { folder.deleteRecursively() } }

    private fun place(site: String) = File(folder, MessageDigest.getInstance("SHA-256").digest(site.toByteArray()).take(12).joinToString("") { "%02x".format(it) } + ".png")
    private companion object { const val MOST = 96 }
}

internal val LocalSiteIcons = staticCompositionLocalOf<SiteIcons?> { null }
