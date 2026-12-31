package com.porch.app.ui.apps.browser

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.porch.app.data.AppState
import java.util.Locale

/** Reads an article aloud with the phone's own voice. */
internal class ReadAloud(context: Context, private val say: List<Say>) {
    var playing by mutableStateOf(false); private set
    var speed by mutableFloatStateOf(1f); private set
    private var at by mutableIntStateOf(0)
    /** The part being read, to show where it is. */
    val part get() = say.getOrNull(at)?.part ?: -1

    private val main = Handler(Looper.getMainLooper())
    private val sound = context.getSystemService(AudioManager::class.java)
    private val kind = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    // a call or another app's sound: stop talking
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(kind).setOnAudioFocusChangeListener({ if (it < 0) pause() }, main).build()
    private var ready = false
    private var gone = false
    private var turn = 0
    private val voice: TextToSpeech = TextToSpeech(context.applicationContext) { state -> main.post { started(state) } }

    private fun started(state: Int) {
        if (gone) return
        if (state != TextToSpeech.SUCCESS) { playing = false; AppState.toast("This phone has no voice to read with. You can add one in the phone's settings, under Text-to-speech."); return }
        ready = true
        val wanted = voiceFor(say.joinToString(" ") { it.text }.take(4000))?.let(Locale::forLanguageTag) ?: Locale.getDefault().takeIf { it.language !in setOf("bn", "hi", "ar", "ja", "ko", "zh", "ru") } ?: Locale.ENGLISH
        if (voice.setLanguage(wanted) < TextToSpeech.LANG_AVAILABLE) {
            playing = false; ready = false
            AppState.toast("This phone has no voice for ${wanted.getDisplayLanguage(Locale.ENGLISH)} yet. You can add it in the phone's settings, under Text-to-speech."); return
        }
        voice.setAudioAttributes(kind)
        voice.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { main.post { if (id == "$turn" && playing) { if (at < say.size - 1) { at++; speak() } else { at = 0; pause() } } } }
            @Deprecated("") override fun onError(id: String?) { main.post { if (id == "$turn") pause() } }
        })
        if (playing) speak()
    }
    private fun speak() {
        if (!ready || gone) return
        voice.setSpeechRate(speed)
        voice.speak(say[at].text, TextToSpeech.QUEUE_FLUSH, null, "${++turn}")
    }
    fun play() {
        if (say.isEmpty()) return
        if (sound?.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_FAILED) return
        playing = true; speak()
    }
    fun pause() { playing = false; turn++; if (ready) voice.stop(); sound?.abandonAudioFocusRequest(focus) }
    fun skip(by: Int) {
        val here = part
        at = if (by > 0) say.indexOfFirst { it.part > here }.takeIf { it >= 0 } ?: at else say.indexOfLast { it.part < here }.takeIf { it >= 0 }?.let { i -> say.indexOfFirst { it.part == say[i].part } } ?: 0
        if (playing) speak()
    }
    fun faster() { speed = when (speed) { 1f -> 1.25f; 1.25f -> 1.5f; 1.5f -> 2f; 2f -> 0.75f; else -> 1f }; if (playing) speak() }
    fun close() { gone = true; pause(); voice.shutdown() }
}
