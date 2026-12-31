package com.porch.app.ui.components

/** Photos already seen since Porch was opened: they stand there at once, without fading in again (a GIF is never kept in memory, so it did every time). */
internal object ShownPhotos {
    private val seen = object : LinkedHashMap<String, Unit>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Unit>?) = size > 500
    }
    @Synchronized fun had(url: String) = seen.containsKey(url)
    @Synchronized fun add(url: String) { seen[url] = Unit }
}
