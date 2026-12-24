package com.porch.app.data

import android.app.ActivityManager
import android.content.Context
import android.os.Build

/** An older or small phone: things that move by themselves in lists stay still, and pictures take half the memory. */
object SlowPhone {
    var yes = false; private set

    fun check(context: Context) {
        val m = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
        val ram = ActivityManager.MemoryInfo().also { m.getMemoryInfo(it) }.totalMem
        yes = m.isLowRamDevice || Build.VERSION.SDK_INT <= 28 || ram in 1..3_300_000_000L || Runtime.getRuntime().availableProcessors() <= 4
    }
}
