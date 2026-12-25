package com.porch.app.data

import android.content.Context
import android.util.Log
import androidx.compose.runtime.mutableStateListOf
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.porch.app.PorchApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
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
) {
    val photoPaths: List<String> get() = listOfNotNull(photoPath) + additionalPhotoPaths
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

    fun retry(id: Long) {
        val chatId = items.firstOrNull { it.id == id }?.chatId ?: return
        update(id) { it.copy(failed = false, waiting = false) }
        scope.launch { flushChat(chatId) }
    }

    fun discard(id: Long) {
        val p = items.firstOrNull { it.id == id } ?: return
        items.removeAll { it.id == id }
        persist()
        cleanup(p)
    }

    private fun cleanup(p: Pending) {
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
            items.filterNot { it.failed }.map { it.chatId }.distinct()
        }
        chats.map { chatId -> async { flushChat(chatId) } }.awaitAll()
        withContext(Dispatchers.Main) { items.none { !it.failed && !Accounts.belongsToAnother(it.profileId) } }
    }

    private suspend fun flushChat(chatId: String) = lanes.inChat(chatId) {
        if (ViewAs.on) return@inChat   // your own waiting messages go when you leave the view
        val pending = withContext(Dispatchers.Main) {
            load()
            items.filter { it.chatId == chatId && !it.failed }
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
            result.onSuccess { msg ->
                val acceptedHere = withContext(Dispatchers.Main) {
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
                cleanup(p)
                if (msg != null) com.porch.app.ui.chats.ChatCache.sentHere(p.profileId, msg)
                if (acceptedHere && msg != null && !msg.isExpired()) sent.tryEmit(p.id to msg)
            }.onFailure { t ->
                val offline = Errors.isOffline(t)
                Log.i("Porch", "outbox: ${if (offline) "waiting for internet" else "refused"}: ${t.message}")
                withContext(Dispatchers.Main) { update(p.id) { it.copy(waiting = offline, failed = !offline) } }
                if (offline) {
                    scheduleWhenOnline()
                    return@inChat // Stop this conversation until connectivity returns.
                }
            }
        }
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
