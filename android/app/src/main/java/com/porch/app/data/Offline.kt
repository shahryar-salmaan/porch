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
    val online: StateFlow<Boolean> = _online.asStateFlow()
    private var started = false

    fun start(context: Context, onBack: () -> Unit) {
        if (started) return
        started = true
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        _online.value = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ?: false
        val request = NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).build()
        runCatching {
            cm.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    val was = _online.value
                    _online.value = true
                    if (!was) onBack()
                }
                override fun onLost(network: Network) {
                    // another network (wifi ↔ mobile data) may still be up
                    _online.value = cm.activeNetwork?.let { it != network && cm.getNetworkCapabilities(it)
                        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true } ?: false
                }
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

    fun clearAll(context: Context) {
        runCatching { File(context.filesDir, "offline").deleteRecursively() }
    }
}
