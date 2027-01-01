package com.porch.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.github.takahirom.roborazzi.captureRoboImage
import com.porch.app.data.AppState
import com.porch.app.data.AppStatus
import com.porch.app.data.FeedPost
import com.porch.app.data.Me
import com.porch.app.data.Profile
import com.porch.app.ui.theme.PorchTheme

/** The app itself and its settings, for screens that ask for them (the picture tests don't start the real app). */
fun fakeApp() {
    val app = PorchApp()
    android.content.ContextWrapper::class.java.getDeclaredMethod("attachBaseContext", android.content.Context::class.java)
        .apply { isAccessible = true }.invoke(app, org.robolectric.RuntimeEnvironment.getApplication())
    fun put(name: String, value: Any) = PorchApp::class.java.getDeclaredField(name).apply { isAccessible = true }.set(null, value)
    put("instance", app)
    put("settings", com.porch.app.data.LocalSettings(app))
}

/** Fake data for screenshots. */
object Fake {
    val me = Profile(id = "me", username = "shahryar", displayName = "Shahryar Salmaan", bio = "Building Porch 🇧🇩", verified = "creator")
    fun signIn() {
        // Just checked: a screen with the tabs would otherwise ask the server in the background, and that error was blamed on the next test.
        AppState::class.java.getDeclaredField("lastCheck").apply { isAccessible = true }.setLong(AppState, System.currentTimeMillis())
        AppState.showForTests(AppStatus.SignedIn(Me("acc", listOf(me), me, null, null)))
    }
    val posts = listOf(
        FeedPost(1, "Evening tea at the lake. Dhaka finally feels cool 🍵", createdAt = "2026-12-17T10:00:00Z", authorId = "a",
            authorUsername = "nadia", authorName = "Nadia Rahman", authorVerified = "creator", likeCount = 24, commentCount = 5, repostCount = 2,
            myReaction = "love", topReactions = listOf("love", "haha"), location = "Dhanmondi Lake"),
        FeedPost(2, "Who's going to the book fair this weekend? Looking for recommendations on new Bangla novels.", createdAt = "2026-12-17T08:00:00Z",
            authorId = "b", authorUsername = "rafi", authorName = "Rafi Ahmed", likeCount = 3, commentCount = 12),
        FeedPost(3, "Shipping a new version of Porch today. Hearts are back by default ❤️", createdAt = "2026-12-16T08:00:00Z",
            authorId = "me", authorUsername = "shahryar", authorName = "Shahryar Salmaan", authorVerified = "creator", feeling = "excited"),
    )
}

fun shot(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
    // Things that move for ever (frames from the shop) would keep a picture waiting: "remove animations" is on, as on some phones.
    android.provider.Settings.Global.putFloat(org.robolectric.RuntimeEnvironment.getApplication().contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    captureRoboImage("build/shots/$name${if (dark) "-dark" else ""}.png") {
        PorchTheme(theme = if (dark) "dark" else "light") {
            androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.background) { content() }
        }
    }
}
