package com.porch.app.ui.calls

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebMessage
import android.webkit.WebMessagePort
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.ContextCompat
import com.porch.app.data.AudioCalls
import com.porch.app.data.Backend
import com.porch.app.data.attempt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.ByteArrayInputStream

@Serializable
internal data class AudioCallUi(
    val mode: String = "loading", val muted: Boolean = false, val pending: Boolean = false,
    val notice: String? = null, val inviter: String? = null, val peers: List<AudioPeer> = emptyList(),
    val playbackRequired: Boolean = false,
)

@Serializable
internal data class AudioPeer(val id: String, val name: String, val state: String)

private const val ORIGIN = "https://porch-call.invalid"
private const val ENTRY = "$ORIGIN/host.html"
private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

/** A packaged WebRTC document, with an origin-bound port instead of a JavaScript interface. */
@SuppressLint("SetJavaScriptEnabled")
internal class AudioCallHost(
    private val view: WebView, private val callId: String, private val started: Boolean,
    private val onUi: (AudioCallUi) -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val manager = view.context.getSystemService(AudioManager::class.java)
    private var focus: AudioFocusRequest? = null
    private var previousMode = AudioManager.MODE_NORMAL
    private var speakerOverride = false
    private var previousSpeaker: Boolean? = null
    private var port: WebMessagePort? = null
    private var closed = false
    private var joined = started
    private var allowMicrophone = false

    init {
        val assets = view.context.assets
        view.settings.apply {
            javaScriptEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            javaScriptCanOpenWindowsAutomatically = false
            mediaPlaybackRequiresUserGesture = false
            domStorageEnabled = false
            mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            setGeolocationEnabled(false)
        }
        view.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) {
                val trusted = request.origin.scheme == "https" && request.origin.authority == "porch-call.invalid"
                val audio = request.resources.toList() == listOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE)
                val allowed = ContextCompat.checkSelfPermission(view.context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                if (!closed && allowMicrophone && trusted && audio && allowed) {
                    request.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
                } else {
                    request.deny()
                }
            }
        }
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                val uri = request.url
                val name = uri.lastPathSegment.orEmpty()
                val allowed = uri.toString() == "$ORIGIN/$name" &&
                    name in setOf("host.html", "host.js", "audio-call.js", "call-session.js")
                if (!allowed) return WebResourceResponse("text/plain", "UTF-8", 403, "Forbidden", emptyMap(), ByteArrayInputStream(byteArrayOf()))
                val type = if (name.endsWith(".html")) "text/html" else "application/javascript"
                return WebResourceResponse(type, "UTF-8", assets.open("calls/$name"))
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (closed || url != ENTRY || port != null) return
                val ports = view.createWebMessageChannel()
                port = ports[0]
                port?.setWebMessageCallback(object : WebMessagePort.WebMessageCallback() {
                    override fun onMessage(port: WebMessagePort, message: WebMessage) {
                        if (!closed) receive(message.data.orEmpty())
                    }
                })
                view.postWebMessage(WebMessage("porch-audio", arrayOf(ports[1])), Uri.parse(ORIGIN))
            }

            override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                onUi(AudioCallUi(mode = "notice", notice = "unsupported"))
                close()
                return true
            }
        }
        view.loadUrl(ENTRY)
    }

    private fun receive(raw: String) {
        val payload = runCatching { Backend.json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return
        if (payload["ready"]?.jsonPrimitive?.booleanOrNull == true) {
            send(buildJsonObject { put("method", "init"); put("started", started); put("visible", true) })
            return
        }
        payload["ui"]?.let { json ->
            val ui = Backend.json.decodeFromJsonElement(AudioCallUi.serializer(), json)
            if (ui.mode in setOf("notice", "ended", "elsewhere", "incoming")) releaseAudio()
            onUi(ui)
            return
        }
        val id = payload["id"] ?: return
        val method = payload["method"]?.jsonPrimitive?.contentOrNull ?: return
        val params = payload["params"]?.jsonObject ?: return
        fun param(key: String) = params[key]?.jsonPrimitive?.contentOrNull
        scope.launch {
            val result = attempt {
                when (method) {
                    "state" -> AudioCalls.state(callId, params["descriptions"]?.jsonPrimitive?.booleanOrNull == true)
                    "action" -> {
                        val action = param("action") ?: error("call_unavailable")
                        if (action == "accept") joined = true
                        AudioCalls.action(callId, action, param("peer"), param("description"))
                        if (action == "leave") { joined = false; releaseAudio() }
                        JsonNull
                    }
                    "invite" -> {
                        AudioCalls.invite(callId, param("peer") ?: error("call_unavailable"))
                        JsonNull
                    }
                    "ice" -> {
                        check(acquireAudio()) { "audio-focus" }
                        attempt { AudioCalls.ice(callId) }.getOrElse { error("relay-unavailable") }
                            .also { allowMicrophone = true }
                    }
                    else -> error("call_unavailable")
                }
            }
            send(buildJsonObject {
                put("id", id)
                result.onSuccess { put("value", it) }.onFailure { error ->
                    val details = (error as? io.github.jan.supabase.exceptions.RestException)?.error ?: error.message.orEmpty()
                    put("error", listOf("call_busy", "call_full", "call_already_invited", "relay-unavailable", "audio-focus")
                        .firstOrNull { it in details } ?: "call_unavailable")
                }
            })
        }
    }

    fun command(method: String, value: String? = null) = send(buildJsonObject {
        put("method", method)
        value?.let { put("value", it) }
    })

    private fun send(message: JsonObject) {
        if (!closed) runCatching { port?.postMessage(WebMessage(message.toString())) }
    }

    private fun acquireAudio(): Boolean {
        if (focus != null) return true
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setOnAudioFocusChangeListener { change ->
                if (change < 0 && focus != null) {
                    onUi(AudioCallUi(mode = "notice", notice = "audio-focus"))
                    close()
                }
            }
            .build()
        if (manager.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
        focus = request
        previousMode = manager.mode
        manager.mode = AudioManager.MODE_IN_COMMUNICATION
        return true
    }

    @Suppress("DEPRECATION")
    fun speaker(enabled: Boolean): Boolean {
        if (focus == null) return false
        if (Build.VERSION.SDK_INT >= 31) {
            if (!enabled) {
                if (speakerOverride) manager.clearCommunicationDevice()
                speakerOverride = false
                return true
            }
            val device = manager.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                ?: return false
            speakerOverride = manager.setCommunicationDevice(device)
            return speakerOverride
        }
        if (previousSpeaker == null) previousSpeaker = manager.isSpeakerphoneOn
        manager.isSpeakerphoneOn = if (enabled) true else previousSpeaker ?: false
        return true
    }

    @Suppress("DEPRECATION")
    private fun releaseAudio() {
        allowMicrophone = false
        if (Build.VERSION.SDK_INT >= 31 && speakerOverride) manager.clearCommunicationDevice()
        speakerOverride = false
        previousSpeaker?.let { manager.isSpeakerphoneOn = it }
        previousSpeaker = null
        focus?.let { request ->
            focus = null
            manager.abandonAudioFocusRequest(request)
            if (manager.mode == AudioManager.MODE_IN_COMMUNICATION) manager.mode = previousMode
        }
    }

    fun close() {
        if (closed) return
        closed = true
        scope.cancel()
        if (joined) cleanupScope.launch { attempt { AudioCalls.action(callId, "leave") } }
        releaseAudio()
        runCatching { port?.close() }
        view.stopLoading()
        (view.parent as? android.view.ViewGroup)?.removeView(view)
        view.destroy()
    }
}
