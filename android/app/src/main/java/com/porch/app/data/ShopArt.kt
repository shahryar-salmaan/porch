package com.porch.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File

/**
 * The shop's drawings already downloaded, by their key (update 123), kept on the phone so they are downloaded only once.
 * They are the same for everyone, so nothing about the person is in the file.
 */
object ShopArt {
    private val format = MapSerializer(String.serializer(), ListSerializer(ArtLayer.serializer()))
    private val turn = Mutex()
    private var known: Map<String, List<ArtLayer>>? = null

    /** The shop, with the drawings this phone has put back in. [ask] gets the keys of those. */
    suspend fun fill(context: Context?, ask: suspend (Set<String>) -> Shop): Shop = withContext(Dispatchers.IO) {
        val have = turn.withLock { known ?: read(context).also { known = it } }
        val shop = ask(have.keys)
        val full = merge(shop, have)
        // only what is in the shop now is kept, so old drawings don't pile up
        val now = full.items.mapNotNull { i -> i.art?.let { a -> i.artKey?.let { it to a } } }.toMap()
        if (now.keys != have.keys) turn.withLock { known = now; write(context, now) }
        full
    }

    internal fun merge(shop: Shop, have: Map<String, List<ArtLayer>>) =
        shop.copy(items = shop.items.map { i -> if (i.art == null && i.artKey != null) i.copy(art = have[i.artKey]) else i })

    private fun file(context: Context) = File(context.cacheDir, "shop_art.json")
    private fun read(context: Context?) = runCatching { Backend.json.decodeFromString(format, file(context!!).readText()) }.getOrDefault(emptyMap())
    private fun write(context: Context?, art: Map<String, List<ArtLayer>>) {
        runCatching {
            val f = file(context ?: return)
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(Backend.json.encodeToString(format, art))
            tmp.renameTo(f)
        }
    }
}
