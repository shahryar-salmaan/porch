package com.porch.app.data

import android.content.Context
import android.util.Log
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.porch.app.PorchApp
import com.porch.app.ui.components.Cut
import com.porch.app.ui.components.FilmCut
import com.porch.app.ui.components.PickedVideo
import com.porch.app.ui.components.shrinkVideo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File

/**
 * Messages you wrote that haven't reached the server yet, like Messenger.
 * Kept on the phone, so with no internet they wait ("Waiting for internet") and go by
 * themselves when the connection is back, even if Porch was closed in between.
 * A message the server refuses (not just no internet) shows "Not sent" with Retry.
 */
@Serializable
data class Pending(
    val id: Long,                 // negative, so it never clashes with a real message
    val chatId: String,
    val profileId: String,
    val body: String = "",
    val photoPath: String? = null, // a shrunk copy, made when you pressed send
    val voicePath: String? = null,
    val voiceMs: Long = 0,
    val voiceWave: String? = null,
    val replyTo: Long? = null,
    val createdAt: String,
    val failed: Boolean = false,
    val clientId: String = java.util.UUID.randomUUID().toString(),
    val waiting: Boolean = false,  // no internet: will go when it's back
    val additionalPhotoPaths: List<String> = emptyList(),
    val uploadedPhotos: Map<String, String> = emptyMap(),
    val sticker: String? = null,   // one of Porch's stickers by name, or a sticker's address
    val video: PendingVideo? = null, // its cover is [photoPath]
) {
    val photoPaths: List<String> get() = listOfNotNull(photoPath) + additionalPhotoPaths
}

/** A video in a chat on its way: what was chosen, then the small file, then what the server knows it by. A retry goes on from there. */
@Serializable
data class PendingVideo(
    val uri: String, val ms: Long, val w: Int, val h: Int, val hasSound: Boolean, val from: Long, val to: Long, val cover: Long, val sound: Boolean,
    val file: String? = null, val seconds: Int = 0, val smallW: Int = 0, val smallH: Int = 0, val sent: VideoRef? = null, val sentCover: String? = null,
) {
    fun film() = FilmCut(android.net.Uri.parse(uri), PickedVideo(ms, w, h, hasSound), Cut(from, to, cover, sound))
    companion object { fun of(f: FilmCut) = PendingVideo(f.uri.toString(), f.about.ms, f.about.w, f.about.h, f.about.hasSound, f.cut.from, f.cut.to, f.cut.cover, f.cut.sound, seconds = f.seconds) }
}

object Outbox {
    val items = mutableStateListOf<Pending>()
    /** temp id -> the real message, so an open chat can swap one for the other. */
    val sent = MutableSharedFlow<Pair<Long, Message>>(extraBufferCapacity = 16)

    /**
     * Messages just sent from here, shown the moment the "sending" copy goes (in the same
     * frame), so the bubble never blinks out and back in while the chat catches up.
     */
    val justSent = mutableStateListOf<Message>()
    // real message id -> the id it had while sending: the chat keeps the same bubble for it
    private val keys = java.util.concurrent.ConcurrentHashMap<Long, Long>()
    /** The id to keep a message's place on screen by (its sending id, once it has been sent). */
    fun keyOf(id: Long): Long = keys[id] ?: id

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lanes = ChatSendLanes(maxInFlight = 2)
    private val sessionLock = Mutex()
    private var loaded = false
    private val ctx get() = PorchApp.instance
    private val store get() = File(ctx.filesDir, "outbox/outbox.json")
    private val serializer = ListSerializer(Pending.serializer())

    fun load() {
        if (loaded) return
        loaded = true
        val saved = runCatching { Backend.json.decodeFromString(serializer, store.readText()) }.getOrDefault(emptyList())
        // after a restart nothing is mid-way any more: waiting ones go again
        items.addAll(saved)
    }

    private fun persist() {
        runCatching {
            store.parentFile?.mkdirs()
            val tmp = File(store.parentFile, "outbox.tmp")
            tmp.writeText(Backend.json.encodeToString(serializer, items.toList()))
            tmp.renameTo(store)
        }
    }

    private fun update(id: Long, f: (Pending) -> Pending) {
        val i = items.indexOfFirst { it.id == id }
        if (i >= 0) { items[i] = f(items[i]); persist() }
    }

    /** Copies a photo or voice clip next to the outbox, so it can still be sent later. */
    fun keepFile(bytes: ByteArray, ext: String): String {
        val dir = File(ctx.filesDir, "outbox").apply { mkdirs() }
        val f = File(dir, "${System.nanoTime()}.$ext")
        f.writeBytes(bytes)
        return f.absolutePath
    }

    fun keepPhotos(uris: List<android.net.Uri>, readPhoto: (android.net.Uri) -> Pair<ByteArray, String>): List<String> {
        val paths = mutableListOf<String>()
        try {
            for (uri in uris) {
                val (bytes, ext) = readPhoto(uri)
                paths.add(keepFile(bytes, ext))
            }
            return paths
        } catch (e: Exception) {
            paths.forEach { File(it).delete() }
            throw e
        }
    }

    fun add(p: Pending) {
        if (ViewAs.on) return AppState.toast("This is a read-only view. Nothing was sent.")
        load()
        items.add(p.copy(waiting = !Connectivity.online.value))
        persist()
        scope.launch { flushChat(p.chatId) }
    }

    // --- videos: made small and sent beside the other messages, so words written meanwhile needn't wait for them
    /** How far each video is, 0 to 1, by the id it has while sending. */
    val far = mutableStateMapOf<Long, Float>()
    private val films = java.util.concurrent.ConcurrentHashMap<Long, Job>()

    /** The video shows in the chat at once and goes by itself, also when the chat, or Porch, is left. */
    fun addVideo(chatId: String, profileId: String, words: String, replyTo: Long?, f: FilmCut) {
        if (ViewAs.on) return AppState.toast("This is a read-only view. Nothing was sent.")
        val p = Pending(id = -System.nanoTime(), chatId = chatId, profileId = profileId, body = words, replyTo = replyTo, createdAt = java.time.Instant.now().toString(), video = PendingVideo.of(f))
        scope.launch {
            // so it can still be opened after Porch was closed, where Android allows it
            runCatching { ctx.contentResolver.takePersistableUriPermission(f.uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val cover = f.picture(ctx) ?: return@launch AppState.toast("This video can't be opened. Try another one.")
            val jpg = keepFile(java.io.ByteArrayOutputStream().also { cover.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, it) }.toByteArray(), "jpg")
            withContext(Dispatchers.Main) { load(); items.add(p.copy(photoPath = jpg)); persist() }
            startVideo(p.id)
        }
    }

    private fun startVideo(id: Long) { films.compute(id) { _, was -> if (was?.isActive == true) was else scope.launch { film(id) } } }

    private suspend fun film(id: Long) {
        if (ViewAs.on) return
        val p = withContext(Dispatchers.Main) { load(); items.firstOrNull { it.id == id && !it.failed } } ?: return
        if (Accounts.belongsToAnother(p.profileId)) return
        withContext(Dispatchers.Main) { update(id) { it.copy(waiting = false) } }
        try {
            val r = attempt { Sending.during("Sending your video") { g -> sendVideo(p) { x -> g.at(x); far[id] = g.far } } }
            r.onSuccess { accepted(p, it) }.onFailure { t ->
                val there = attempt { Repo.sentMessage(p.chatId, p.profileId, p.clientId) }.getOrNull()
                if (there != null) accepted(p, there)
                else {
                    val offline = Errors.isOffline(t) && t !is androidx.media3.transformer.ExportException
                    refused(p, t, offline); if (offline) scheduleWhenOnline() else AppState.toast(Sending.trouble(t))
                }
            }
        } finally { far.remove(id) }
    }

    private suspend fun sendVideo(p: Pending, progress: (Float) -> Unit): Message {
        var v = p.video!!
        suspend fun keep(n: PendingVideo) { v = n; withContext(Dispatchers.Main) { update(p.id) { it.copy(video = n) } } }
        val words = p.body.ifBlank { Videos.WORDS }
        if (v.sent == null || v.sentCover == null) {
            if (v.file?.let { File(it).exists() } != true) {
                runCatching { ctx.contentResolver.openFileDescriptor(android.net.Uri.parse(v.uri), "r")!!.close() }.onFailure { throw IllegalStateException("video_gone") }
                val small = shrinkVideo(ctx, v.film()) { progress(it * Sending.SMALL) }
                val home = File(File(ctx.filesDir, "outbox").apply { mkdirs() }, small.file.name)
                if (!small.file.renameTo(home)) { small.file.copyTo(home, overwrite = true); small.file.delete() }
                keep(v.copy(file = home.absolutePath, seconds = small.seconds, smallW = small.w, smallH = small.h))
            }
            progress(Sending.SMALL)
            if (!sessionLock.withLock { Backend.ensureSession(waitMillis = 3000) }) throw java.io.IOException("no session")
            val (ref, cover) = Videos.upload(p.profileId, p.chatId, ReadyVideo(File(v.file!!), File(p.photoPath!!).readBytes(), v.seconds, v.smallW, v.smallH), { progress(Sending.SMALL + it * (0.99f - Sending.SMALL)) })
            keep(v.copy(sent = ref, sentCover = cover))
        }
        return Repo.sendMessage(p.chatId, p.profileId, words, p.replyTo, listOf(v.sentCover!!), clientId = p.clientId, video = v.sent)
    }

    fun retry(id: Long) {
        val chatId = items.firstOrNull { it.id == id }?.chatId ?: return
        update(id) { it.copy(failed = false, waiting = false) }
        if (items.any { it.id == id && it.video != null }) { startVideo(id); return }
        scope.launch { flushChat(chatId) }
    }

    fun discard(id: Long) {
        val p = items.firstOrNull { it.id == id } ?: return
        items.removeAll { it.id == id }
        persist()
        cleanup(p)
    }

    private fun cleanup(p: Pending) {
        films.remove(p.id)?.cancel()
        p.video?.let { v -> v.file?.let { runCatching { File(it).delete() } }
            runCatching { ctx.contentResolver.releasePersistableUriPermission(android.net.Uri.parse(v.uri), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
        p.photoPaths.forEach { runCatching { File(it).delete() } }
        p.voicePath?.let { runCatching { File(it).delete() } }
    }

    /** Tries to send everything that isn't marked "Not sent". Safe to call often. */
    fun flush() {
        scope.launch { flushNow() }
    }

    /** Sends oldest first within each chat. Unrelated chats can make progress independently. */
    suspend fun flushNow(): Boolean = coroutineScope {
        val chats = withContext(Dispatchers.Main) {
            load()
            items.filter { it.video != null && !it.failed }.forEach { startVideo(it.id) }
            items.filter { !it.failed && it.video == null }.map { it.chatId }.distinct()
        }
        chats.map { chatId -> async { flushChat(chatId) } }.awaitAll()
        films.values.toList().joinAll()
        withContext(Dispatchers.Main) { items.none { !it.failed && !Accounts.belongsToAnother(it.profileId) } }
    }

    private suspend fun flushChat(chatId: String) = lanes.inChat(chatId) {
        if (ViewAs.on) return@inChat   // your own waiting messages go when you leave the view
        val pending = withContext(Dispatchers.Main) {
            load()
            items.filter { it.chatId == chatId && !it.failed && it.video == null }
        }
        for (p in pending) {
            if (!sessionLock.withLock { Backend.ensureSession(waitMillis = 3000) }) return@inChat
            if (Accounts.belongsToAnother(p.profileId)) continue   // goes when you switch back to that account
            val result = lanes.sendOne {
                // Sign-out/discard can remove this item while it waits for a send slot.
                val stillQueued = withContext(Dispatchers.Main) {
                    items.any { it.clientId == p.clientId && !it.failed }
                }
                if (!stillQueued) return@sendOne null
                runCatching {
                    try { send(p) } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        val accepted = attempt { Repo.sentMessage(p.chatId, p.profileId, p.clientId) }.getOrNull()
                        if (accepted != null) accepted
                        else if ((e as? io.github.jan.supabase.postgrest.exception.PostgrestRestException)?.code == "23505" &&
                            attempt { Repo.chatSendExpired(p.chatId, p.clientId) }.getOrDefault(false)) null
                        else throw e
                    }
                }
            } ?: continue
            result.exceptionOrNull()?.let { if (it is CancellationException) throw it }
            result.onSuccess { accepted(p, it) }.onFailure { t ->
                refused(p, t)
                if (Errors.isOffline(t)) {
                    scheduleWhenOnline()
                    return@inChat // Stop this conversation until connectivity returns.
                }
            }
        }
    }

    /** The server has it: the "sending" copy becomes the real message ([msg] null: its timer already ran out). */
    private suspend fun accepted(p: Pending, msg: Message?) {
        var last = p   // with the files made since it was read
        val acceptedHere = withContext(Dispatchers.Main) {
            items.firstOrNull { it.id == p.id }?.let { last = it }
            if (items.none { it.clientId == p.clientId }) return@withContext false
            // Swap in the accepted message, unless its timer already ran out.
            if (msg != null && !msg.isExpired()) {
                if (p.voicePath != null && msg.audioUrl != null) com.porch.app.ui.chats.VoicePlayback.renamed(p.voicePath, msg.audioUrl)
                keys[msg.id] = p.id
                justSent.add(msg)
                if (justSent.size > 60) justSent.removeAt(0)
            }
            items.removeAll { it.id == p.id }
            persist()
            AppState.bumpChats()
            true
        }
        if (msg != null) com.porch.app.ui.chats.ChatCache.sentHere(p.profileId, msg)
        if (acceptedHere && msg != null && !msg.isExpired()) sent.tryEmit(p.id to msg)
        cleanup(last)
    }

    private suspend fun refused(p: Pending, t: Throwable, offline: Boolean = Errors.isOffline(t)) {
        Log.i("Porch", "outbox: ${if (offline) "waiting for internet" else "refused"}: ${t.message}")
        withContext(Dispatchers.Main) { update(p.id) { it.copy(waiting = offline, failed = !offline) } }
    }

    private suspend fun send(p: Pending): Message = when {
        p.voicePath != null -> Repo.sendVoice(p.chatId, p.profileId, File(p.voicePath).readBytes(), p.voiceMs, p.replyTo, p.clientId, p.voiceWave)
        p.sticker != null -> Repo.sendMessage(p.chatId, p.profileId, "", p.replyTo,
            listOf(com.porch.app.ui.chats.Stickers.sendUrl(ctx, p.profileId, p.sticker)), p.clientId)
        else -> {
            val urls = p.photoPaths.map { path ->
                p.uploadedPhotos[path] ?: Repo.uploadPhoto(
                    p.profileId, File(path).readBytes(), ext = path.substringAfterLast('.'), chatId = p.chatId,
                ).also { url ->
                    withContext(Dispatchers.Main) {
                        update(p.id) { it.copy(uploadedPhotos = it.uploadedPhotos + (path to url)) }
                    }
                }
            }
            Repo.sendMessage(p.chatId, p.profileId, p.body, p.replyTo, urls, p.clientId)
        }
    }

    /** Lets Android send waiting messages once there's internet, even with Porch closed. */
    fun scheduleWhenOnline() {
        val req = OneTimeWorkRequestBuilder<OutboxWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("porch-outbox", ExistingWorkPolicy.REPLACE, req)
    }

    /** An account left this phone: only what its profiles were still sending. */
    fun clear(profiles: List<String>) {
        val theirs = items.filter { it.profileId in profiles }
        theirs.forEach(::cleanup)
        items.removeAll(theirs)
        persist()
    }

    /** Signing out: nothing waiting should go as the next person. */
    fun clear() {
        items.toList().forEach(::cleanup)
        items.clear()
        justSent.clear(); keys.clear()
        persist()
    }
}

class OutboxWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result =
        if (runCatching { Outbox.flushNow() }.getOrDefault(false)) Result.success() else Result.retry()
}
