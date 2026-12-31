package com.porch.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import android.graphics.Color
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.porch.app.data.AppState
import com.porch.app.data.AppStatus
import com.porch.app.data.Backend
import com.porch.app.data.DeviceSettings
import com.porch.app.ui.PendingLink
import com.porch.app.ui.PorchRoot
import com.porch.app.ui.theme.PorchTheme
import io.github.jan.supabase.auth.handleDeeplinks

class MainActivity : ComponentActivity() {
    override fun onStart() { super.onStart(); com.porch.app.notify.TripAlarm.goOn(this, "open") }   // a trip the phone had closed

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { AppState.status.value == AppStatus.Starting }
        enableEdgeToEdge()
        if (savedInstanceState == null) handleLink(intent)
        setContent {
            val settings by PorchApp.settings.flow.collectAsState(initial = DeviceSettings())
            // Clock and battery icons follow Porch's theme, not only the phone's.
            val systemDark = isSystemInDarkTheme()
            val dark = when (settings.theme) { "dark" -> true; "light" -> false; else -> systemDark }
            LaunchedEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                    else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            PorchTheme(settings.theme, settings.dynamicColor) { WithLinks { com.porch.app.calls.WithCallBar { PorchRoot() } }; com.porch.app.calls.CallFirstDialog(); CrashReportPrompt() }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLink(intent)
    }

    private fun handleLink(intent: Intent?) {
        if (com.porch.app.ui.components.ShareInto.read(this, intent)) { com.porch.app.data.ViewAs.leave(); return }   // shared from another app
        val sent = intent?.data ?: return
        // porch.bd/@nadia, tapped anywhere on the phone, opens their profile here
        val uri = if (sent.scheme == "https") com.porch.app.ui.porchWebLink(sent.toString(), BuildConfig.SITE_URL)?.let { android.net.Uri.parse(it.appUri()) } ?: return else sent
        if (uri.scheme != "porch") return
        if (uri.host == Backend.AUTH_HOST) {
            // A sign-in link from an email (confirm address, or reset password).
            if (!Backend.isConfigured) return
            val recovery = (uri.fragment ?: "").contains("type=recovery") || (uri.query ?: "").contains("type=recovery")
            if (!recovery && (uri.fragment ?: "").contains("access_token=")) AppState.keepBeforeLink()   // a new account beside yours
            runCatching {
                Backend.client.handleDeeplinks(intent) {
                    if (recovery) AppState.passwordRecovery.value = true
                    AppState.reload()
                }
            }
            return
        }
        com.porch.app.data.ViewAs.leave()   // a link or notification from outside is for you, not for the person being viewed
        PendingLink.uri.value = uri
    }
}

/** Every link in Porch goes through here (see PorchLinks). */
@androidx.compose.runtime.Composable
private fun WithLinks(content: @androidx.compose.runtime.Composable () -> Unit) {
    val usual = androidx.compose.ui.platform.LocalUriHandler.current
    val here = androidx.compose.ui.platform.LocalContext.current
    val links = androidx.compose.runtime.remember(usual, here) { com.porch.app.ui.apps.browser.PorchUriHandler(here, usual) }
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalUriHandler provides links, content = content)
}
