package com.porch.app.ui.apps.browser

import android.content.Context

/**
 * Answers one question, for everything a page wants to load: is this site known for ads or tracking?
 * The list (assets/adblock.txt, made by tools/adblock.py) stays on the phone; nobody is asked. A site counts with
 * everything under it: "doubleclick.net" also stops "ad.doubleclick.net". Kept as sorted numbers: 80 KB, no waiting.
 */
internal class AdList(names: Sequence<String>) {
    private val all: LongArray = names.map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.map { code(it, 0) }.toList().toLongArray().also { it.sort() }
    val size get() = all.size

    fun has(site: String): Boolean {
        val s = site.lowercase().trimEnd('.')
        var at = 0
        while (true) {
            val dot = s.indexOf('.', at)
            if (dot < 0) return false   // only "com" is left
            if (all.binarySearch(code(s, at)) >= 0) return true
            at = dot + 1
        }
    }

    private companion object {
        /** FNV-1a: 64 bits, so two of ten thousand names meeting is as good as impossible. */
        fun code(s: String, from: Int): Long {
            var h = -3750763034362895579L
            for (i in from until s.length) { h = h xor s[i].code.toLong(); h *= 1099511628211L }
            return h
        }
    }
}

internal object AdBlocker {
    @Volatile private var list: AdList? = null

    /** Read once; called off the main thread. */
    fun load(context: Context) {
        if (list == null) synchronized(this) { if (list == null) list = runCatching { context.assets.open("adblock.txt").bufferedReader().useLines { AdList(it) } }.getOrNull() }
    }

    /** [page] is the site being read: what a site loads from itself always comes. */
    fun stops(url: String, page: String): Boolean {
        val site = siteOf(url)
        if (site.isEmpty() || site == page || page.isNotEmpty() && (site.endsWith(".$page") && page.count { it == '.' } >= 1)) return false
        return list?.has(site) == true
    }
    fun knows(url: String): Boolean = siteOf(url).let { it.isNotEmpty() && list?.has(it) == true }
}
