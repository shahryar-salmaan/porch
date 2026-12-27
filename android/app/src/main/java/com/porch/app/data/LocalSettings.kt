package com.porch.app.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.store by preferencesDataStore(name = "porch_settings")

/** Settings kept only on this phone (never sent anywhere). */
data class DeviceSettings(
    val theme: String = "system",            // system | light | dark
    val dynamicColor: Boolean = false,        // use wallpaper colours (Android 12+)
    val askedNotifications: Boolean = false,
    val lastUpdateCheck: Long = 0,
    val searchHistory: List<String> = emptyList(),
    // Experimental activity sharing (all off by default)
    val activityEnabled: Boolean = false,
    val activityMedia: Boolean = false,
    val activityApps: Boolean = false,
    val activityGames: Boolean = false,
    val activityAllowed: Set<String> = emptySet(),   // app package names the person ticked
    val activityProfile: String = "",                // which profile shares it
    val dataSaver: Boolean = false,                  // feed photos wait for a tap on mobile data
    /** Videos on posts that play by themselves: always, wifi or never. */
    val autoPlay: String = "wifi",
)

class LocalSettings(private val context: Context) {
    private object K {
        val theme = stringPreferencesKey("theme")
        val dynamic = booleanPreferencesKey("dynamic_color")
        val asked = booleanPreferencesKey("asked_notifications")
        val lastUpdate = longPreferencesKey("last_update_check")
        val history = stringPreferencesKey("search_history")
        val actOn = booleanPreferencesKey("activity_enabled")
        val actMedia = booleanPreferencesKey("activity_media")
        val actApps = booleanPreferencesKey("activity_apps")
        val actGames = booleanPreferencesKey("activity_games")
        val actAllowed = stringSetPreferencesKey("activity_allowed")
        val actProfile = stringPreferencesKey("activity_profile")
        val dataSaver = booleanPreferencesKey("data_saver")
        val autoPlay = stringPreferencesKey("auto_play")
    }

    val flow: Flow<DeviceSettings> = context.store.data.map { p ->
        DeviceSettings(
            theme = p[K.theme] ?: "system",
            dynamicColor = p[K.dynamic] ?: false,
            askedNotifications = p[K.asked] ?: false,
            lastUpdateCheck = p[K.lastUpdate] ?: 0,
            searchHistory = (p[K.history] ?: "").split('\n').filter { it.isNotBlank() },
            activityEnabled = p[K.actOn] ?: false,
            activityMedia = p[K.actMedia] ?: false,
            activityApps = p[K.actApps] ?: false,
            activityGames = p[K.actGames] ?: false,
            activityAllowed = p[K.actAllowed] ?: emptySet(),
            activityProfile = p[K.actProfile] ?: "",
            dataSaver = p[K.dataSaver] ?: false,
            autoPlay = p[K.autoPlay] ?: if (SlowPhone.yes) "never" else "wifi",
        )
    }

    suspend fun current(): DeviceSettings = flow.first()

    suspend fun setTheme(v: String) = context.store.edit { it[K.theme] = v }
    suspend fun setDynamicColor(v: Boolean) = context.store.edit { it[K.dynamic] = v }
    suspend fun setDataSaver(v: Boolean) = context.store.edit { it[K.dataSaver] = v }
    suspend fun setAutoPlay(v: String) = context.store.edit { it[K.autoPlay] = v }
    suspend fun setAskedNotifications() = context.store.edit { it[K.asked] = true }
    suspend fun setLastUpdateCheck(v: Long) = context.store.edit { it[K.lastUpdate] = v }

    suspend fun addSearch(q: String) = context.store.edit { p ->
        if (ViewAs.on) return@edit
        val list = (listOf(q.trim()) + (p[K.history] ?: "").split('\n')).filter { it.isNotBlank() }.distinct().take(10)
        p[K.history] = list.joinToString("\n")
    }
    suspend fun clearSearchHistory() = context.store.edit { it.remove(K.history) }
    suspend fun removeSearch(q: String) = context.store.edit { p ->
        p[K.history] = (p[K.history] ?: "").split('\n').filter { it.isNotBlank() && it != q }.joinToString("\n")
    }

    suspend fun setActivity(
        enabled: Boolean? = null, media: Boolean? = null, apps: Boolean? = null, games: Boolean? = null,
        allowed: Set<String>? = null, profile: String? = null,
    ) = context.store.edit { p ->
        enabled?.let { p[K.actOn] = it }
        media?.let { p[K.actMedia] = it }
        apps?.let { p[K.actApps] = it }
        games?.let { p[K.actGames] = it }
        allowed?.let { p[K.actAllowed] = it }
        profile?.let { p[K.actProfile] = it }
    }

    suspend fun clearActivity() = context.store.edit { p ->
        listOf(K.actOn, K.actMedia, K.actApps, K.actGames).forEach { p.remove(it) }
        p.remove(K.actAllowed); p.remove(K.actProfile)
    }
}
