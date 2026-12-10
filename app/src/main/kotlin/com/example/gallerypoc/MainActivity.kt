package com.example.gallerypoc

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.gallerypoc.core.backup.provider.AuthorizationStep
import com.example.gallerypoc.core.backup.provider.ProviderAuthState
import com.example.gallerypoc.provider.telegram.TdClientHost
import com.example.gallerypoc.provider.telegram.TelegramAccount
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                HarnessScreen(app = application as GalleryVaultApp)
            }
        }
    }
}

@Composable
private fun HarnessScreen(app: GalleryVaultApp) {
    val host = app.telegramHost
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(text = "Gallery POC", style = MaterialTheme.typography.headlineMedium)
            Text(text = "Build: ${BuildConfig.BUILD_TYPE}", style = MaterialTheme.typography.bodyMedium)
            Text(text = "Phase 0 harness", style = MaterialTheme.typography.titleMedium)

            TdlibVersionPanel(host)
            TestDcToggle(app)
            if (host.isConfigured) AuthPanel(host) else CredentialsMissingPanel()
            PlaceholderPanel("Pick files (system Photo Picker)")
            PlaceholderPanel("Queue + debug panel")
            PlaceholderPanel("Reconcile / Rebuild index / Download + verify")
        }
    }
}

@Composable
private fun TdlibVersionPanel(host: TdClientHost) {
    var version by remember { mutableStateOf("Loading TDLib…") }
    LaunchedEffect(host) {
        version = try {
            "TDLib ${host.tdlibVersion()}"
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            "TDLib version unavailable"
        }
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Text(text = version, modifier = Modifier.padding(16.dp))
    }
}

@Composable
private fun TestDcToggle(app: GalleryVaultApp) {
    if (!BuildConfig.DEBUG) return
    var enabled by remember { mutableStateOf(app.isTestDcEnabled()) }
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = "Use Telegram test DC", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Debug only. Applies after restarting the app.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Switch(
                checked = enabled,
                onCheckedChange = {
                    enabled = it
                    app.setTestDcEnabled(it)
                },
            )
        }
    }
}
@Composable
private fun CredentialsMissingPanel() {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(text = "Telegram credentials are missing", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Add TG_API_ID and TG_API_HASH to local.properties (never commit it), " +
                    "then rebuild the app. See docs/HUMAN_TASKS.md (H-1).",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun AuthPanel(host: TdClientHost) {
    val auth by host.authState.collectAsState()
    val account by host.account.collectAsState()
    val error by host.authError.collectAsState()
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(text = "Telegram sign-in", style = MaterialTheme.typography.titleMedium)
            error?.let {
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            when (val state = auth) {
                is ProviderAuthState.Ready -> AuthorizedPanel(host, account)
                is ProviderAuthState.NeedsAuthorization -> AuthStepPanel(host, state.step)
                ProviderAuthState.SignedOut -> Text(
                    "Signed out. Restart the app to sign in again.",
                    style = MaterialTheme.typography.bodyMedium,
                )

                is ProviderAuthState.Failed -> Text(
                    "Sign-in failed (${state.error.kind.name}" +
                        state.error.code?.let { " $it" }.orEmpty() + ").",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun AuthorizedPanel(host: TdClientHost, account: TelegramAccount?) {
    val scope = rememberCoroutineScope()
    val label = if (account == null) {
        "Signed in. Preparing the account…"
    } else {
        val tier = if (account.isPremium) "Premium" else "free account"
        "Signed in as user ${account.userId} ($tier)"
    }
    Text(text = label, style = MaterialTheme.typography.bodyMedium)
    Button(onClick = { scope.launch { host.logOut() } }) {
        Text("Log out")
    }
}

@Composable
private fun AuthStepPanel(host: TdClientHost, step: AuthorizationStep) {
    when (step) {
        AuthorizationStep.PHONE -> CredentialForm(
            label = "Phone number",
            hint = "Test DC format: 99966XYYYY",
            keyboardType = KeyboardType.Phone,
            onSubmit = { host.submitPhone(it.trim()) },
        )

        AuthorizationStep.CODE -> CredentialForm(
            label = "Login code",
            keyboardType = KeyboardType.Number,
            onSubmit = { host.submitCode(it.trim()) },
        )

        AuthorizationStep.PASSWORD -> CredentialForm(
            label = "2FA password",
            password = true,
            onSubmit = { host.submitPassword(it) },
        )

        AuthorizationStep.EMAIL -> CredentialForm(
            label = "Email address",
            keyboardType = KeyboardType.Email,
            onSubmit = { host.submitEmail(it.trim()) },
        )

        AuthorizationStep.EMAIL_CODE -> CredentialForm(
            label = "Email code",
            keyboardType = KeyboardType.Number,
            onSubmit = { host.submitEmailCode(it.trim()) },
        )

        AuthorizationStep.OTHER -> Text(
            "Waiting for TDLib…",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/** Credentials stay in composition memory only and are cleared as soon as they are submitted. */
@Composable
private fun CredentialForm(
    label: String,
    onSubmit: suspend (String) -> Unit,
    hint: String? = null,
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    var value by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    if (hint != null) {
        Text(text = hint, style = MaterialTheme.typography.bodySmall)
    }
    OutlinedTextField(
        value = value,
        onValueChange = { value = it },
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = Modifier.fillMaxWidth(),
    )
    Button(
        enabled = value.isNotBlank(),
        onClick = {
            val submitted = value
            value = ""
            scope.launch { onSubmit(submitted) }
        },
    ) {
        Text("Continue")
    }
}

@Composable
private fun PlaceholderPanel(label: String) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Text(text = label, modifier = Modifier.padding(16.dp))
    }
}
