package com.porch.app

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.request.allowRgb565
import coil3.request.crossfade
import com.porch.app.data.AppState
import com.porch.app.data.LocalSettings
import com.porch.app.notify.Notifier

/** Starts once when the app process starts. */
class PorchApp : Application(), SingletonImageLoader.Factory {
    override fun onCreate() {
        super.onCreate()
        instance = this
        CrashLog.install(this)
        settings = LocalSettings(this)
        com.porch.app.data.SlowPhone.check(this)
        Notifier.createChannels(this)
        Notifier.refreshShortcutsAfterUpdate(this)
        com.porch.app.notify.ChatHeads.watchApp(this)
        com.porch.app.ui.apps.browser.BrowserOutside.watch(this)
        AppState.start()
        // Messages written with no internet wait in the outbox; send them when it's back.
        com.porch.app.data.Accounts.load()
        com.porch.app.data.Outbox.load()
        com.porch.app.data.Connectivity.start(this) { com.porch.app.data.Outbox.flush(); com.porch.app.data.MiniApps.syncAll(); AppState.bump(); AppState.bumpChats() }
        com.porch.app.data.Outbox.flush()
        com.porch.app.notify.Reminders.watch(this)
    }

    // Pictures are cached in memory and on disk so scrolling stays smooth.
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.2).build() }
            .diskCache { DiskCache.Builder().directory(cacheDir.resolve("images")).maxSizeBytes(150L * 1024 * 1024).build() }
            .crossfade(true)
            .allowRgb565(com.porch.app.data.SlowPhone.yes)
            // animated GIFs (profile pictures, photos) play instead of standing still
            .components {
                add(com.porch.app.ui.chats.ChatPhotoCache)
                add(com.porch.app.data.PhotoHost)
                if (android.os.Build.VERSION.SDK_INT >= 28) add(coil3.gif.AnimatedImageDecoder.Factory())
                else add(coil3.gif.GifDecoder.Factory())
            }
            .build()

    companion object {
        lateinit var instance: PorchApp
            private set
        lateinit var settings: LocalSettings
            internal set   // tests give their own: they don't start the whole app
    }
}
