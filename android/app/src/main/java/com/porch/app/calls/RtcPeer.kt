package com.porch.app.calls

import android.content.Context
import android.media.MediaRecorder
import kotlinx.coroutines.suspendCancellableCoroutine
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.audio.JavaAudioDeviceModule
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class IceHost(val urls: List<String>, val user: String?, val password: String?)

/** The voice connection: Google's WebRTC, the same as in browsers. Made for one call and thrown away after it. */
class RtcPeer(context: Context, hosts: List<IceHost>, private val onWay: (CallWay) -> Unit, private val onLink: (PeerLink) -> Unit) : CallPeer {
    private val sound: JavaAudioDeviceModule
    private val factory: PeerConnectionFactory
    private val source: AudioSource
    private val voice: AudioTrack
    private val link: PeerConnection
    private var closed = false

    init {
        val app = context.applicationContext
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(app).createInitializationOptions())
        sound = JavaAudioDeviceModule.builder(app).setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION).createAudioDeviceModule()
        factory = PeerConnectionFactory.builder().setAudioDeviceModule(sound).createPeerConnectionFactory()
        val want = MediaConstraints().apply { listOf("googEchoCancellation", "googNoiseSuppression", "googAutoGainControl", "googHighpassFilter").forEach { mandatory.add(MediaConstraints.KeyValuePair(it, "true")) } }
        source = factory.createAudioSource(want)
        voice = factory.createAudioTrack("voice", source)
        val config = PeerConnection.RTCConfiguration(hosts.map { h ->
            PeerConnection.IceServer.builder(h.urls).apply { h.user?.let(::setUsername); h.password?.let(::setPassword) }.createIceServer()
        }).apply {
            // always through Cloudflare, so nobody learns where the other one is connected
            iceTransportsType = PeerConnection.IceTransportsType.RELAY
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
            rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            // from Wi-Fi to mobile data and back without a new call
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }
        link = factory.createPeerConnection(config, object : PeerConnection.Observer {
            override fun onIceCandidate(c: IceCandidate) = onWay(CallWay(c.sdp, c.sdpMid, c.sdpMLineIndex))
            override fun onConnectionChange(s: PeerConnection.PeerConnectionState) {
                when (s) {
                    PeerConnection.PeerConnectionState.CONNECTED -> onLink(PeerLink.Connected)
                    PeerConnection.PeerConnectionState.DISCONNECTED -> onLink(PeerLink.Disconnected)
                    PeerConnection.PeerConnectionState.FAILED -> onLink(PeerLink.Failed)
                    else -> {}
                }
            }
            override fun onSignalingChange(s: PeerConnection.SignalingState) {}
            override fun onIceConnectionChange(s: PeerConnection.IceConnectionState) {}
            override fun onIceConnectionReceivingChange(on: Boolean) {}
            override fun onIceGatheringChange(s: PeerConnection.IceGatheringState) {}
            override fun onIceCandidatesRemoved(c: Array<out IceCandidate>) {}
            override fun onAddStream(s: MediaStream) {}
            override fun onRemoveStream(s: MediaStream) {}
            override fun onDataChannel(c: DataChannel) {}
            override fun onRenegotiationNeeded() {}
            override fun onAddTrack(r: RtpReceiver, s: Array<out MediaStream>) {}
        }) ?: throw IllegalStateException("call_way")
        link.addTrack(voice, listOf("porch"))
    }

    override val mine: String? get() = if (closed) null else link.localDescription?.description
    override val waitsForAnswer: Boolean get() = !closed && link.signalingState() == PeerConnection.SignalingState.HAVE_LOCAL_OFFER
    override val described: Boolean get() = !closed && link.remoteDescription != null

    private suspend fun made(ask: (SdpObserver) -> Unit): SessionDescription = suspendCancellableCoroutine { go ->
        ask(object : SdpObserver {
            override fun onCreateSuccess(d: SessionDescription) { if (go.isActive) go.resume(d) }
            override fun onCreateFailure(why: String?) { if (go.isActive) go.resumeWithException(IllegalStateException(why)) }
            override fun onSetSuccess() {}
            override fun onSetFailure(why: String?) {}
        })
    }
    private suspend fun set(ask: (SdpObserver) -> Unit): Unit = suspendCancellableCoroutine { go ->
        ask(object : SdpObserver {
            override fun onSetSuccess() { if (go.isActive) go.resume(Unit) }
            override fun onSetFailure(why: String?) { if (go.isActive) go.resumeWithException(IllegalStateException(why)) }
            override fun onCreateSuccess(d: SessionDescription) {}
            override fun onCreateFailure(why: String?) {}
        })
    }

    override suspend fun offer(fresh: Boolean) {
        val want = MediaConstraints().apply { if (fresh) mandatory.add(MediaConstraints.KeyValuePair("IceRestart", "true")) }
        val d = made { link.createOffer(it, want) }
        set { link.setLocalDescription(it, d) }
    }
    override suspend fun answer() {
        val d = made { link.createAnswer(it, MediaConstraints()) }
        set { link.setLocalDescription(it, d) }
    }
    override suspend fun take(offer: Boolean, sdp: String) =
        set { link.setRemoteDescription(it, SessionDescription(if (offer) SessionDescription.Type.OFFER else SessionDescription.Type.ANSWER, sdp)) }
    override suspend fun add(way: CallWay) { if (!closed) link.addIceCandidate(IceCandidate(way.mid, way.index, way.candidate)) }

    fun speak(on: Boolean) { if (!closed) voice.setEnabled(on) }
    /** Quiet both ways while a normal phone call is going on. */
    fun hear(on: Boolean) { if (!closed) sound.setSpeakerMute(!on) }

    override fun close() {
        if (closed) return
        closed = true
        // it can take a moment, and the screen shouldn't wait for it
        Thread { runCatching { link.dispose(); voice.dispose(); source.dispose(); factory.dispose(); sound.release() } }.start()
    }

    companion object {
        /** WebRTC is packed for real phones only; the test phones on computers have none. */
        val available: Boolean by lazy { runCatching { java.io.File(com.porch.app.PorchApp.instance.applicationInfo.nativeLibraryDir, "libjingle_peerconnection_so.so").exists() }.getOrDefault(false) }
    }
}
