package com.porch.app.ui.apps.browser

import android.content.Context
import android.util.AtomicFile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Everything the Browser remembers for one Porch profile. */
@Serializable internal data class BrowserKept(
    val marks: List<Mark> = START_MARKS,
    val visits: List<Visit> = emptyList(),
    val tabs: List<SavedTab> = emptyList(),
    val tabAt: Int = 0,
    val engine: String = "Google",
    val block: Boolean = true,
    /** Sites where the person let ads through. */
    val allowed: List<String> = emptyList(),
    val stopped: Long = 0,
    /** Pages can't open other ones by themselves (on this phone). */
    val popups: Boolean = true,
    val saveData: Boolean = false,
    val dark: Boolean = true,
    val textSize: Int = 100,
    val keepHistory: Boolean = true,
    val keepTabs: Boolean = true,
    /** Links in Porch open here instead of in the phone's own browser. */
    val porchLinks: Boolean = false,
    /** The tools that stand first in the panel, by name. */
    val menu: List<String> = Tool.USUAL,
    val translateTo: String = "bn",
    /** What the person hid on a site. */
    val hidden: Map<String, List<String>> = emptyMap(),
    val saved: List<SavedPage> = emptyList(),
    /** Sites the person took off the start page; the ones opened often stand there by themselves. */
    val notOften: List<String> = emptyList(),
    /** When "Continue" was taken away: only a page opened after that stands there again. */
    val doneAt: Long = 0,
    /** "Keep your sign-ins": a site was signed in to, it was offered once over the page, its card was taken away. */
    val signedIn: Boolean = false,
    val keepOffered: Boolean = false,
    val keepAway: Boolean = false,
)

/** A few useful places so the first page isn't empty; anyone can take them away. */
internal val START_MARKS = listOf(
    Mark("https://www.prothomalo.com/", "Prothom Alo"), Mark("https://www.thedailystar.net/", "The Daily Star"),
    Mark("https://en.wikipedia.org/", "Wikipedia"), Mark("https://www.espncricinfo.com/", "Cricinfo"),
)

/**
 * Kept in a file on the phone, one per Porch profile, in the folder Android never backs up. Nothing here is ever sent
 * to Porch's server or written to a log.
 */
internal class BrowserStore private constructor(private val file: AtomicFile) {
    var kept by mutableStateOf(BrowserKept()); private set
    val icons = SiteIcons(File(file.baseFile.parentFile, file.baseFile.nameWithoutExtension + ".icons"), scope)
    private val pages = File(file.baseFile.parentFile, file.baseFile.nameWithoutExtension + ".pages")
    fun pageFile(id: String) = File(pages, id.filter { it.isLetterOrDigit() || it == '-' } + ".mht")
    fun forgetPage(p: SavedPage) { change { k -> k.copy(saved = k.saved.filter { it.id != p.id }) }; scope.launch { pageFile(p.id).delete() } }
    /** Keeps the page as it stands, to read without internet. */
    fun savePage(web: android.webkit.WebView, url: String, title: String, done: (Boolean) -> Unit) {
        val id = java.util.UUID.randomUUID().toString()
        val to = pageFile(id)
        pages.mkdirs()
        web.saveWebArchive(to.path, false) { made ->
            val size = if (made == null || closed) 0 else to.length()
            if (size > 0) change { k -> k.copy(saved = listOf(SavedPage(id, url, title, System.currentTimeMillis(), size)) + k.saved) } else to.delete()
            done(size > 0)
        }
    }
    @Volatile var closed = false; private set
    private var saving: Job? = null
    private val writing = Mutex()

    fun change(now: Boolean = false, how: (BrowserKept) -> BrowserKept) {
        val before = kept.visits.size
        kept = how(kept)
        if (kept.visits.size < before) icons.only((kept.marks.map { it.url } + kept.visits.map { it.url } + kept.tabs.map { it.url }).map { siteOf(it, true) }.toSet())
        saving?.cancel()
        saving = scope.launch { if (!now) delay(600); write() }
    }
    private suspend fun write() = writing.withLock {
        if (closed) return@withLock
        val text = json.encodeToString(BrowserKept.serializer(), kept).toByteArray()
        file.baseFile.parentFile?.mkdirs()
        val out = runCatching { file.startWrite() }.getOrNull() ?: return@withLock
        runCatching { out.write(text) }.onSuccess { file.finishWrite(out) }.onFailure { file.failWrite(out) }
    }
    private fun close() { closed = true; saving?.cancel(); icons.clear(); scope.launch { pages.deleteRecursively() }; scope.launch { writing.withLock { file.delete() } } }

    companion object {
        private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val open = mutableMapOf<String, BrowserStore>()
        private fun place(c: Context, profile: String) = AtomicFile(File(File(c.noBackupFilesDir, "browser"), profile.filter { it.isLetterOrDigit() || it == '-' } + ".json"))

        fun of(c: Context, profile: String): BrowserStore = synchronized(open) { open.getOrPut(profile) {
            BrowserStore(place(c, profile)).also { s -> runCatching { json.decodeFromString(BrowserKept.serializer(), s.file.readFully().decodeToString()) }.onSuccess { s.kept = it } }
        } }

        /** Signing out: what these profiles kept goes. */
        fun clear(c: Context, profiles: List<String>) = synchronized(open) {
            profiles.forEach { p -> open.remove(p)?.close() ?: scope.launch { place(c, p).run { File(baseFile.parentFile, baseFile.nameWithoutExtension + ".icons").deleteRecursively(); File(baseFile.parentFile, baseFile.nameWithoutExtension + ".pages").deleteRecursively(); delete() } } }
        }
    }
}
