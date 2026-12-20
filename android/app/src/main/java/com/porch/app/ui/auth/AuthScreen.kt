package com.porch.app.ui.auth

import androidx.compose.ui.unit.sp
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.porch.app.BuildConfig
import com.porch.app.R
import java.security.MessageDigest
import java.util.UUID
import com.porch.app.data.AppState
import com.porch.app.data.Errors
import com.porch.app.data.Repo
import com.porch.app.data.attempt
import com.porch.app.ui.components.BusyButton
import com.porch.app.ui.components.PasswordField
import com.porch.app.ui.components.passwordProblem
import com.porch.app.ui.theme.Space
import kotlinx.coroutines.launch

private enum class Mode { SignIn, Reset }

/** Continue with Google, sign in with a password, or request password recovery. */
@Composable
fun AuthScreen() {
    var byCode by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    fun clearCode() { byCode = false; code = ""; replacement = ""; confirmation = "" }
    var mode by rememberSaveable { mutableStateOf(Mode.SignIn) }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var notice by rememberSaveable { mutableStateOf<String?>(null) }
    var triedSubmit by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val context = LocalContext.current

    fun switchTo(m: Mode) { clearCode(); mode = m; error = null; notice = null; triedSubmit = false }

    val emailOk = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(email.trim())
    val pwProblem = if (password.isEmpty()) "Enter your password." else null

    fun submit() {
        triedSubmit = true
        error = null; notice = null
        if (!emailOk) { error = "Enter a valid email address."; return }
        when (mode) {
            Mode.SignIn -> if (password.isEmpty()) { error = "Enter your password."; return }
            Mode.Reset -> if (byCode) {
                if (code.isBlank()) { error = "Enter your recovery code."; return }
                passwordProblem(replacement)?.let { error = it; return }
                if (replacement != confirmation) { error = "The passwords don't match."; return }
            } else Unit
        }
        if (busy) return
        busy = true
        if (mode == Mode.Reset && byCode) {
            scope.launch {
                try {
                    Repo.recoverWithCode(email, code, replacement)
                    password = ""
                    switchTo(Mode.SignIn)
                    notice = "Password changed. Sign in with your new password."
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    error = Errors.message(e) + " Check your email and code. If the code has expired or was already used, request another one."
                } finally { busy = false }
            }
            return
        }
        scope.launch {
            val r = attempt {
                when (mode) {
                    Mode.SignIn -> { Repo.signIn(email, password); null }
                    Mode.Reset -> { Repo.sendPasswordReset(email); "reset" }
                }
            }
            busy = false
            r.onSuccess {
                when (it) {
                    "reset" -> notice = "If an account uses $email, we sent it a link to choose a new password."
                }
            }.onFailure { error = Errors.message(it) }
        }
    }

    fun continueWithGoogle() {
        if (busy) return
        val clientId = BuildConfig.GOOGLE_WEB_CLIENT_ID
        if (clientId.isBlank()) {
            error = "Google sign-in is unavailable in this build."
            return
        }
        busy = true
        error = null
        scope.launch {
            try {
                val rawNonce = UUID.randomUUID().toString()
                val nonce = MessageDigest.getInstance("SHA-256")
                    .digest(rawNonce.toByteArray()).joinToString("") { "%02x".format(it) }
                val option = GetSignInWithGoogleOption.Builder(clientId).setNonce(nonce).build()
                val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
                val credential = CredentialManager.create(context).getCredential(context, request).credential
                check(credential is CustomCredential &&
                    credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
                val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
                Repo.signInWithGoogle(token, rawNonce)
            } catch (_: GetCredentialCancellationException) {
                // The user dismissed the account picker.
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                error = "Could not continue with Google. Please try again."
            } finally {
                busy = false
            }
        }
    }

    // A themed surface, so every word follows light or dark mode.
    androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = Space.xl, vertical = Space.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            painterResource(R.drawable.ic_porch_logo), contentDescription = null,
            modifier = Modifier.size(76.dp).shadow(18.dp, androidx.compose.foundation.shape.RoundedCornerShape(20.dp), clip = true),
        )
        Spacer(Modifier.height(Space.lg))
        Text(
            androidx.compose.ui.text.buildAnnotatedString {
                append("porch")
                withStyle(androidx.compose.ui.text.SpanStyle(color = com.porch.app.ui.theme.PorchOrange)) { append(".") }
            },
            color = MaterialTheme.colorScheme.onBackground,
            style = MaterialTheme.typography.displaySmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Black, letterSpacing = (-1.5).sp),
        )
        Spacer(Modifier.height(Space.xs))
        Text(
            "Your friends, your neighbourhood.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(Space.xl))

        Card(
            // no box around the form: just the fields on the page
            colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
            modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(),
        ) {
            AnimatedContent(targetState = mode, label = "auth mode") { m ->
                Column(Modifier.padding(vertical = Space.md), verticalArrangement = Arrangement.spacedBy(Space.md)) {
                    Text(
                        when (m) { Mode.SignIn -> "Sign in"; Mode.Reset -> "Reset your password" },
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    OutlinedTextField(
                        value = email, onValueChange = { email = it.trim() }, label = { Text("Email") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false,
                            imeAction = if (m == Mode.Reset) ImeAction.Done else ImeAction.Next),
                        isError = triedSubmit && !emailOk,
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (m == Mode.Reset) {
                        Text("If no email arrives in a few minutes, contact Porch and we'll help you reset it.",
                            style = MaterialTheme.typography.bodyMedium)
                        TextButton(enabled = !busy, onClick = {
                            if (byCode) clearCode() else byCode = true
                            notice = null; error = null
                        }) { Text(if (byCode) "Use an email link instead" else "Use a code from Porch") }
                        if (byCode) {
                            OutlinedTextField(value = code, onValueChange = { code = it.trim() },
                                label = { Text("One-time recovery code") }, singleLine = true, enabled = !busy,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth())
                            PasswordField(replacement, { replacement = it }, "New password", isNew = true, imeAction = ImeAction.Next)
                            PasswordField(confirmation, { confirmation = it }, "Type it again", isNew = true, onDone = { submit() })
                        }
                    }
                    if (m != Mode.Reset) {
                        PasswordField(
                            value = password, onValueChange = { password = it },
                            label = "Password",
                            isError = triedSubmit && pwProblem != null,
                            onDone = { submit() },
                        )
                    }
                    if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    if (notice != null) Text(notice!!, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
                    BusyButton(
                        text = when (m) { Mode.SignIn -> "Sign in"; Mode.Reset -> if (byCode) "Save password" else "Send reset link" },
                        busy = busy,
                        onClick = { submit() },
                    )
                    if (m == Mode.SignIn) {
                        androidx.compose.material3.OutlinedButton(
                            onClick = { continueWithGoogle() },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Continue with Google") }
                    }
                }
            }
        }
        if (mode == Mode.SignIn) {
            TextButton(onClick = { switchTo(Mode.Reset) }) {
                Text("Forgot your password?", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Spacer(Modifier.height(Space.lg))
        androidx.compose.material3.HorizontalDivider(
            Modifier.widthIn(max = 480.dp).fillMaxWidth(), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        )
        Spacer(Modifier.height(Space.sm))
        if (mode == Mode.Reset) {
            TextButton(onClick = { switchTo(Mode.SignIn) }) { Text("Back to sign in") }
        }
    }
    }
}

/** Shown after opening a password-reset link. */
@Composable
fun NewPasswordScreen() {
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun save() {
        val problem = passwordProblem(password)
        if (problem != null) { error = problem; return }
        if (password != confirm) { error = "The two passwords don't match."; return }
        busy = true
        scope.launch {
            attempt { Repo.setNewPassword(password) }
                .onSuccess { AppState.passwordRecovery.value = false; AppState.toast("Password changed") }
                .onFailure { error = Errors.message(it) }
            busy = false
        }
    }
    androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(Space.xl),
        verticalArrangement = Arrangement.spacedBy(Space.md, Alignment.CenterVertically),
    ) {
        Text("Choose a new password", style = MaterialTheme.typography.headlineSmall)
        PasswordField(password, { password = it }, "New password", isNew = true, imeAction = ImeAction.Next,
            supporting = if (password.isEmpty()) "At least 8 characters, with letters and numbers." else passwordProblem(password) ?: "✓ Good password")
        PasswordField(confirm, { confirm = it }, "Type it again", isNew = true, onDone = { save() })
        if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error)
        BusyButton("Save password", busy, onClick = { save() })
        TextButton(onClick = { AppState.passwordRecovery.value = false }) { Text("Not now") }
    }
    }
}

/** "I'm 18 or older and agree to the Terms of Service and Privacy Policy", with links to the website. */
@Composable
internal fun TermsCheck(checked: Boolean, onChange: (Boolean) -> Unit) {
    val site = com.porch.app.BuildConfig.SITE_URL.trimEnd('/')
    val link = androidx.compose.ui.text.TextLinkStyles(androidx.compose.ui.text.SpanStyle(
        color = MaterialTheme.colorScheme.primary, textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline))
    androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.Top) {
        androidx.compose.material3.Checkbox(checked, onChange)
        Text(
            androidx.compose.ui.text.buildAnnotatedString {
                append("I'm 18 or older and agree to the ")
                withLink(androidx.compose.ui.text.LinkAnnotation.Url("$site/#/terms", link)) { append("Terms of Service") }
                append(" and ")
                withLink(androidx.compose.ui.text.LinkAnnotation.Url("$site/#/privacy", link)) { append("Privacy Policy") }
                append(".")
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}
