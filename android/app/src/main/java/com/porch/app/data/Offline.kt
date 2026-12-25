package com.porch.app.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.KSerializer
import java.io.File

/**
 * Whether the phone has internet right now. Screens show "No internet connection",
 * and waiting messages are sent as soon as it comes back.
 */
object Connectivity {
    private val _online = MutableStateFlow(true)
    private val _metered = MutableStateFlow(false)
    /** True on mobile data (or a hotspot that counts data): Data saver holds back feed photos then. */
    val metered: StateFlow<Boolean> = _metered.asStateFlow()
    val online: StateFlow<Boolean> = _online.asStateFlow()
    private var started = false

    // Every network that has internet right now (wifi and mobile data can both be up).
    private val networks = java.util.Collections.synchronizedSet(mutableSetOf<Network>())

    fun start(context: Context, onBack: () -> Unit) {
        if (started) return
        started = true
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        fun update() {
            val was = _online.value
            // Trust the list of networks; ask the phone directly as a second opinion, so a
            // missed callback (switching wifi ↔ data) can't leave "No internet" stuck on.
            val now = networks.isNotEmpty() || (cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
                ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true)
            _online.value = now
            _metered.value = runCatching { cm.isActiveNetworkMetered }.getOrDefault(false)
            if (now && !was) onBack()
        }
        _online.value = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ?: true
        _metered.value = runCatching { cm.isActiveNetworkMetered }.getOrDefault(false)
        val request = NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build()
        runCatching {
            cm.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { networks.add(network); update() }
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) networks.add(network) else networks.remove(network)
                    update()
                }
                override fun onLost(network: Network) { networks.remove(network); update() }
                override fun onUnavailable() { update() }
            })
        }
    }
}

/**
 * Things already loaded (your chats and their recent messages), saved on the phone so
 * they still open with no internet, like Messenger. One folder per profile; signing out
 * deletes it all.
 */
object OfflineStore {
    /** The app, or null in screenshot tests where it hasn't started. */
    val app: Context? get() = runCatching { com.porch.app.PorchApp.instance }.getOrNull()

    private fun dir(context: Context, profileId: String) =
        File(context.filesDir, "offline/${profileId.filter { it.isLetterOrDigit() || it == '-' }}").apply { mkdirs() }

    private fun file(context: Context, profileId: String, key: String) =
        File(dir(context, profileId), key.filter { it.isLetterOrDigit() || it == '-' } + ".json")

    fun <T> save(context: Context, profileId: String, key: String, serializer: KSerializer<T>, value: T) {
        if (ViewAs.keepsNothing(profileId)) return
        runCatching {
            val f = file(context, profileId, key)
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(Backend.json.encodeToString(serializer, value))
            tmp.renameTo(f)
        }
    }

    fun <T> load(context: Context, profileId: String, key: String, serializer: KSerializer<T>): T? = runCatching {
        val f = file(context, profileId, key)
        if (f.exists()) Backend.json.decodeFromString(serializer, f.readText()) else null
    }.getOrNull()

    /** One profile's things only (its account left this phone, others stay). */
    fun clear(context: Context, profileId: String) { runCatching { dir(context, profileId).deleteRecursively() } }

    fun clearAll(context: Context) {
        runCatching { File(context.filesDir, "offline").deleteRecursively() }
    }
}
