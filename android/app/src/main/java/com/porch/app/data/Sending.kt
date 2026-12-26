package com.porch.app.data

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.porch.app.PorchApp
import com.porch.app.notify.SendingService
import com.porch.app.ui.components.FilmCut
import com.porch.app.ui.components.shrinkVideo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * What is on its way while you do other things (videos in chats, posts with a video, stories): made small and sent
 * after its screen has closed. As long as something is, [SendingService] keeps Android from stopping Porch.
 */
object Sending {
    class Going(val what: String) {
        /** 0 to 1. It never goes back, also when a video is made once more, smaller. */
        var far by mutableFloatStateOf(0f); private set
        fun at(p: Float) { if (p > far) { far = p.coerceIn(0f, 1f); SendingService.changed() } }
    }
    val all = mutableStateListOf<Going>()

    suspend fun <T> during(what: String, work: suspend (Going) -> T): T {
        val g = Going(what)
        try {
            withContext(Dispatchers.Main.immediate) { all.add(g); SendingService.start(PorchApp.instance) }
            return work(g)
        } finally {
            withContext(NonCancellable + Dispatchers.Main.immediate) { all.remove(g); SendingService.changed() }
        }
    }

    /** Making a video small takes about this part of the whole way; the rest is sending it. */
    const val SMALL = 0.55f

    /** What to say when a video, or something with one, didn't go. */
    fun trouble(e: Throwable): String = when {
        e is androidx.media3.transformer.ExportException -> "Your phone couldn't make this video small. Try a shorter part, or another video."
        "file_too_big" in e.message.orEmpty() -> "This video is still too big. Cut it a little shorter and try again."
        e is SecurityException || e is java.io.FileNotFoundException || "video_gone" in e.message.orEmpty() -> "This video can't be opened any more. Please choose it again."
        else -> Errors.message(e)
    }
}

/** A video chosen for a post: made small while you still write. */
class FilmMaking(context: Context, val film: FilmCut) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    var far by mutableFloatStateOf(0f); private set
    var problem by mutableStateOf<String?>(null); private set
    var cover by mutableStateOf<Bitmap?>(null); private set
    private var made: ReadyVideo? = null
    private var ready: Deferred<ReadyVideo> = make(context.applicationContext)

    private fun make(c: Context) = scope.async {
        launch { cover = film.picture(c) }
        try {
            Sending.during("Making your video small") { g -> shrinkVideo(c, film) { p -> g.at(p); far = maxOf(far, p) } }.also { made = it; far = 1f }
        } catch (e: CancellationException) { throw e } catch (e: Exception) { problem = Sending.trouble(e); throw e }
    }
    suspend fun ready(): ReadyVideo {
        if (ready.isCompleted && ready.getCompletionExceptionOrNull() != null) { problem = null; far = 0f; ready = make(PorchApp.instance) }
        return ready.await()
    }
    /** Not wanted any more, or sent. */
    fun forget() { ready.cancel(); made?.forget() }
}

/** A story or a post that goes on being shared after its screen closed. [work] can be done again when it failed. */
class BackSend(val kind: String, val me: String, private val done: suspend () -> Unit, private val forget: () -> Unit, private val work: suspend (progress: (Float) -> Unit) -> Unit) {
    var far by mutableFloatStateOf(0f); private set
    var problem by mutableStateOf<String?>(null); private set
    private var job: Job? = null

    internal fun go() {
        problem = null; far = 0f
        job = AppState.finish {
            attempt {
                while (ViewAs.on) delay(1000)   // nothing is written while the owner looks at someone else's Porch
                if (Accounts.belongsToAnother(me)) error("other_account")
                Sending.during(if (kind == STORY) "Sharing your story" else "Sharing your post") { g -> work { p -> g.at(p); if (p > far) far = p } }
            }.onSuccess {
                BackSends.all.remove(this@BackSend); forget()
                AppState.toast(if (kind == STORY) "Added to your story" else "Posted")
                done()
            }.onFailure {
                problem = if (it.message == "other_account") "Switch back to the account it is from, then try again." else Sending.trouble(it)
                AppState.toast(if (kind == STORY) "Your story wasn't shared. Tap your picture on Home to try again." else "Your post wasn't shared. You can try again on Home.")
            }
        }
    }
    fun again() { if (problem != null) go() }
    fun drop() { job?.cancel(); BackSends.all.remove(this); forget() }
    companion object { const val STORY = "story"; const val POST = "post" }
}

object BackSends {
    val all = mutableStateListOf<BackSend>()
    fun of(kind: String, me: String?): BackSend? = all.filter { it.kind == kind && it.me == me }.let { l -> l.firstOrNull { it.problem != null } ?: l.firstOrNull() }
    fun start(b: BackSend) { all.add(b); b.go() }
    /** Signing out: nothing goes on as someone who left this phone. */
    fun clear(profiles: List<String>? = null) = all.filter { profiles == null || it.me in profiles }.forEach { it.drop() }
}
