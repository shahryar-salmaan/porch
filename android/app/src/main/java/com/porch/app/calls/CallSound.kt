package com.porch.app.calls

import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator

enum class CallRoute { Phone, Speaker, Headset, Bluetooth }

/** The phone's own ringtone and shaking. Quiet on silent, only shaking on vibrate, nothing in "Do not disturb". */
class CallRinger(private val c: Context) {
    private var player: MediaPlayer? = null
    @Suppress("DEPRECATION") private val shaker = c.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    private val how = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()

    fun start() {
        val audio = c.getSystemService(AudioManager::class.java) ?: return
        val filter = c.getSystemService(NotificationManager::class.java)?.currentInterruptionFilter
        if (filter != null && filter != NotificationManager.INTERRUPTION_FILTER_ALL && filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN) return
        val mode = audio.ringerMode
        if (mode == AudioManager.RINGER_MODE_NORMAL) {
            for (uri in listOfNotNull(RingtoneManager.getActualDefaultRingtoneUri(c, RingtoneManager.TYPE_RINGTONE), RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))) {
                val p = MediaPlayer()
                if (runCatching { p.setAudioAttributes(how); p.setDataSource(c, uri); p.isLooping = true; p.prepare(); p.start() }.isSuccess) { player = p; break }
                p.release()
            }
        }
        @Suppress("DEPRECATION")
        if (mode != AudioManager.RINGER_MODE_SILENT) runCatching { shaker?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 600, 300, 600, 1500), 0), how) }
    }
    fun stop() {
        runCatching { player?.stop() }; runCatching { player?.release() }; player = null
        runCatching { shaker?.cancel() }
    }
}

/** Where the voice comes out during a call, and everything that is put back after it. */
class CallAudio(private val c: Context, private val onRoutes: (CallRoute, List<CallRoute>) -> Unit, private val onHeld: (Boolean) -> Unit) {
    private val audio = c.getSystemService(AudioManager::class.java)!!
    private val hand = Handler(Looper.getMainLooper())
    private var sound: MediaPlayer? = null
    private var on = false
    private var modeBefore = AudioManager.MODE_NORMAL
    private var chosen: CallRoute? = null
    private var now = CallRoute.Phone
    private val near = c.getSystemService(PowerManager::class.java)?.takeIf { it.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK) }
        ?.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "porch:call-near")?.apply { setReferenceCounted(false) }
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
        .setAudioAttributes(VOICE)
        .setOnAudioFocusChangeListener({ change -> if (on) onHeld(change != AudioManager.AUDIOFOCUS_GAIN && change != AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) }, hand).build()
    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) { chosen = null; route() }   // headphones just put in: use them
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = route()
    }

    fun start() {
        if (on) return
        leaving?.stop()   // the call before this one is still saying goodbye
        on = true
        modeBefore = audio.mode
        audio.requestAudioFocus(focus)
        audio.mode = AudioManager.MODE_IN_COMMUNICATION
        audio.registerAudioDeviceCallback(devices, hand)   // also calls back at once with what is there now
        route()
    }

    /**
     * What you hear until they pick up, round and round: call_wait while their phone is looked for, call_rings while it
     * rings there. Porch's own files (tools/call_sounds.py): the phone's tone maker crackled (Dec 2026).
     */
    fun play(file: Int?, again: Boolean = true) {
        runCatching { sound?.release() }; sound = null
        if (file != null) runCatching { sound = MediaPlayer.create(c, file, VOICE, audio.generateAudioSessionId())?.apply { isLooping = again; start() } }
    }

    private fun kind(type: Int): CallRoute? = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> CallRoute.Phone
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> CallRoute.Speaker
        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET -> CallRoute.Headset
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> CallRoute.Bluetooth
        else -> if (Build.VERSION.SDK_INT >= 31 && type == AudioDeviceInfo.TYPE_BLE_HEADSET) CallRoute.Bluetooth else null
    }
    private fun outs() = if (Build.VERSION.SDK_INT >= 31) audio.availableCommunicationDevices else audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList()

    fun choose(r: CallRoute) { chosen = r; route() }

    private fun route() {
        if (!on) return
        val there = outs().mapNotNull { kind(it.type) }.distinct()
        val want = routeOf(there, chosen)
        now = want
        runCatching {
            if (Build.VERSION.SDK_INT >= 31) outs().firstOrNull { kind(it.type) == want }?.let { audio.setCommunicationDevice(it) }
            else @Suppress("DEPRECATION") {
                if (want == CallRoute.Bluetooth) { audio.startBluetoothSco(); audio.isBluetoothScoOn = true } else { audio.isBluetoothScoOn = false; audio.stopBluetoothSco() }
                audio.isSpeakerphoneOn = want == CallRoute.Speaker
            }
        }
        // held to the ear, the screen goes dark so the cheek presses nothing
        runCatching { if (want == CallRoute.Phone) near?.acquire(6 * 3600_000L) else near?.release() }
        onRoutes(want, routesToOffer(there))
    }

    /** A short sound that it is over, then everything is put back. */
    fun end() {
        if (!on) return
        leaving?.stop(); leaving = this
        play(com.porch.app.R.raw.call_end, again = false)
        runCatching { if (near?.isHeld == true) near.release() }
        hand.postDelayed({ stop() }, 650)
    }

    fun stop() {
        if (leaving === this) leaving = null
        play(null)
        if (!on) return
        on = false
        audio.unregisterAudioDeviceCallback(devices)
        runCatching { if (near?.isHeld == true) near.release() }
        runCatching {
            if (Build.VERSION.SDK_INT >= 31) audio.clearCommunicationDevice()
            else @Suppress("DEPRECATION") { audio.isBluetoothScoOn = false; audio.stopBluetoothSco(); audio.isSpeakerphoneOn = false }
        }
        audio.mode = modeBefore
        audio.abandonAudioFocusRequest(focus)
    }

    private companion object {
        val VOICE: AudioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        var leaving: CallAudio? = null
    }
}

/** What was chosen when it is still there; else headphones before the phone itself. */
fun routeOf(there: List<CallRoute>, chosen: CallRoute?): CallRoute =
    chosen?.takeIf { it in there } ?: listOf(CallRoute.Bluetooth, CallRoute.Headset, CallRoute.Phone).firstOrNull { it in there } ?: CallRoute.Speaker
/** With headphones in the wire, the phone's own ear piece can't be used. */
fun routesToOffer(there: List<CallRoute>): List<CallRoute> = CallRoute.entries.filter { it in there && !(it == CallRoute.Phone && CallRoute.Headset in there) }
