package com.example.gallerypoc.provider.telegram

import android.content.Context
import android.os.Build
import com.example.gallerypoc.core.backup.provider.AuthorizationStep
import com.example.gallerypoc.core.backup.provider.ProviderAuthState
import com.example.gallerypoc.core.backup.provider.ProviderException
import com.example.gallerypoc.core.model.BackupTargetRegistrar
import com.example.gallerypoc.core.model.DestinationType
import com.example.gallerypoc.core.model.ProviderError
import com.example.gallerypoc.core.model.ProviderErrorKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume

/** Process-wide TDLib settings. Empty credentials are a supported state; the UI explains them. */
data class TdClientConfig(
    val apiId: Int,
    val apiHash: String,
    val useTestDc: Boolean,
    val applicationVersion: String,
) {
    val isConfigured: Boolean get() = apiId > 0 && apiHash.isNotBlank()
}

/** Authorized account data used by the harness and later by the upload engine (PRD §8.2). */
data class TelegramAccount(
    val userId: Long,
    val isPremium: Boolean,
    val savedMessagesChatId: Long,
)

internal data class TdlibDirectories(
    val database: File,
    val files: File,
)

/** Production and test DC never share a TDLib database (PRD §8.1). */
internal fun tdlibDirectories(root: File, useTestDc: Boolean): TdlibDirectories =
    if (useTestDc) {
        TdlibDirectories(File(root, "test/database"), File(root, "test/files"))
    } else {
        TdlibDirectories(File(root, "live/database"), File(root, "live/files"))
    }

/**
 * The single owner of the process-wide TDLib [Client] (PRD §4.5). It applies the pinned
 * `setTdlibParameters`, runs the authorization state machine and registers the Saved Messages
 * backup target after Ready. No phone number, code, password or database key is logged.
 */
class TdClientHost(
    context: Context,
    private val config: TdClientConfig,
    private val targetRegistrar: BackupTargetRegistrar,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mapper = TdAuthStateMapper()
    private val auth = MutableStateFlow<ProviderAuthState>(
        ProviderAuthState.NeedsAuthorization(AuthorizationStep.OTHER),
    )
    private val accountFlow = MutableStateFlow<TelegramAccount?>(null)
    private val authErrorFlow = MutableStateFlow<String?>(null)
    private val updateFlow = MutableSharedFlow<TdGatewayUpdate>(extraBufferCapacity = 64)
    private val keyStore = TdDatabaseKeyStore(appContext)
    private val directories = tdlibDirectories(appContext.filesDir, config.useTestDc)

    // The update handler can fire before Client.create returns, so requests await this signal.
    private val clientReady = CompletableDeferred<Client>()

    init {
        clientReady.complete(
            Client.create(
                { update -> (update as? TdApi.Update)?.let(::onUpdate) },
                { _ -> },
                { _ -> },
            ),
        )
    }

    internal val gateway: TdGateway = Gateway()

    val authState: StateFlow<ProviderAuthState> = auth.asStateFlow()

    val account: StateFlow<TelegramAccount?> = accountFlow.asStateFlow()

    /** Last failed credential submission; the auth step itself stays retryable. */
    val authError: StateFlow<String?> = authErrorFlow.asStateFlow()

    /** False when `TG_API_ID` / `TG_API_HASH` are empty; the harness shows setup instructions. */
    val isConfigured: Boolean get() = config.isConfigured

    suspend fun submitPhone(phoneNumber: String) = runCommand { gateway.submitPhone(phoneNumber) }

    suspend fun submitCode(code: String) = runCommand { gateway.submitCode(code) }

    suspend fun submitPassword(password: String) = runCommand { gateway.submitPassword(password) }

    suspend fun submitEmail(email: String) = runCommand { gateway.submitEmail(email) }

    suspend fun submitEmailCode(code: String) = runCommand { gateway.submitEmailCode(code) }

    suspend fun logOut() = runCommand { gateway.logOut() }

    suspend fun tdlibVersion(): String = when (val result = request(TdApi.GetOption("version"))) {
        is TdApi.OptionValueString -> result.value
        is TdApi.OptionValueInteger -> result.value.toString()
        is TdApi.OptionValueBoolean -> result.value.toString()
        is TdApi.Error -> throw TdRequestException(result.code, result.message)
        else -> result.toString()
    }

    private suspend fun runCommand(command: suspend () -> Unit) {
        try {
            authErrorFlow.value = null
            command()
        } catch (timeout: TimeoutCancellationException) {
            authErrorFlow.value = COMMAND_FAILED
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            authErrorFlow.value = COMMAND_FAILED
        }
    }

    private fun onUpdate(update: TdApi.Update) {
        when (update) {
            is TdApi.UpdateAuthorizationState -> handleAuthorization(update.authorizationState)
            else -> Unit
        }
    }

    private fun handleAuthorization(state: TdApi.AuthorizationState) {
        val stage = state.toAuthStage()
        authErrorFlow.value = null
        auth.value = mapper.map(stage)
        when (stage) {
            TdAuthStage.WAIT_TDLIB_PARAMETERS -> {
                if (config.isConfigured) scope.launch { applyTdlibParameters() }
            }

            TdAuthStage.READY -> scope.launch { loadAuthorizedAccount() }
            else -> Unit
        }
    }

    private suspend fun applyTdlibParameters() {
        try {
            directories.database.mkdirs()
            directories.files.mkdirs()
            val key = keyStore.loadOrCreate()
            try {
                val parameters = TdApi.SetTdlibParameters(
                    config.useTestDc,
                    directories.database.absolutePath,
                    directories.files.absolutePath,
                    key,
                    true,
                    true,
                    true,
                    false,
                    config.apiId,
                    config.apiHash,
                    Locale.getDefault().language.ifBlank { "en" },
                    Build.MODEL.ifBlank { "Android" },
                    Build.VERSION.RELEASE.ifBlank { "unknown" },
                    config.applicationVersion,
                )
                request(parameters).orThrow()
            } finally {
                key.fill(0)
            }
        } catch (timeout: TimeoutCancellationException) {
            auth.value = failedState(timeout)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            auth.value = failedState(error)
        }
    }

    private suspend fun loadAuthorizedAccount() {
        try {
            val user = request(TdApi.GetMe()).orThrow() as TdApi.User
            val chat = request(TdApi.CreatePrivateChat(user.id, false)).orThrow() as TdApi.Chat
            if (auth.value !is ProviderAuthState.Ready) return
            targetRegistrar.activateTarget(
                providerType = PROVIDER_TYPE,
                accountIdentifier = user.id.toString(),
                destinationType = DestinationType.SAVED_MESSAGES,
                destinationChatId = chat.id.toString(),
            )
            accountFlow.value = TelegramAccount(
                userId = user.id,
                isPremium = user.isPremium,
                savedMessagesChatId = chat.id,
            )
        } catch (timeout: TimeoutCancellationException) {
            failIfAuthorized(timeout)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            failIfAuthorized(error)
        }
    }

    private fun failIfAuthorized(error: Throwable) {
        if (auth.value is ProviderAuthState.Ready) {
            accountFlow.value = null
            auth.value = failedState(error)
        }
    }

    private suspend fun request(function: TdApi.Function<*>): TdApi.Object =
        withTimeout(REQUEST_TIMEOUT_MS) {
            val activeClient = clientReady.await()
            suspendCancellableCoroutine { continuation ->
                activeClient.send(function) { result ->
                    if (continuation.isActive) continuation.resume(result)
                }
            }
        }

    private fun TdApi.Object.orThrow(): TdApi.Object = when (this) {
        is TdApi.Error -> throw TdRequestException(code, message)
        else -> this
    }

    private fun failedState(error: Throwable): ProviderAuthState.Failed = when (error) {
        is TdRequestException -> ProviderAuthState.Failed(
            ProviderError(error.code, GENERIC_ERROR, ProviderErrorKind.API),
        )

        is TimeoutCancellationException -> ProviderAuthState.Failed(
            ProviderError(null, GENERIC_ERROR, ProviderErrorKind.TIMEOUT),
        )

        else -> ProviderAuthState.Failed(
            ProviderError(null, GENERIC_ERROR, ProviderErrorKind.UNKNOWN),
        )
    }

    private inner class Gateway : TdGateway {
        override val authState: StateFlow<ProviderAuthState> get() = this@TdClientHost.authState

        override val account: StateFlow<TelegramAccount?> get() = this@TdClientHost.account

        override val updates: Flow<TdGatewayUpdate> = updateFlow.asSharedFlow()

        override suspend fun submitPhone(phoneNumber: String) {
            val settings = TdApi.PhoneNumberAuthenticationSettings(
                false,
                false,
                false,
                false,
                false,
                null,
                emptyArray<String>(),
            )
            request(TdApi.SetAuthenticationPhoneNumber(phoneNumber, settings)).orThrow()
        }

        override suspend fun submitCode(code: String) {
            request(TdApi.CheckAuthenticationCode(code)).orThrow()
        }

        override suspend fun submitPassword(password: String) {
            request(TdApi.CheckAuthenticationPassword(password)).orThrow()
        }

        override suspend fun submitEmail(email: String) {
            request(TdApi.SetAuthenticationEmailAddress(email)).orThrow()
        }

        override suspend fun submitEmailCode(code: String) {
            request(TdApi.CheckAuthenticationEmailCode(TdApi.EmailAddressAuthenticationCode(code)))
                .orThrow()
        }

        override suspend fun logOut() {
            request(TdApi.LogOut()).orThrow()
        }

        // shortcut: uploads arrive with the P0-07 pipeline; nothing calls this before then.
        override suspend fun send(request: TdSendRequest): TdSendHandle =
            throw ProviderException(
                ProviderError(null, GENERIC_ERROR, ProviderErrorKind.UNKNOWN),
            )
    }

    private companion object {
        const val PROVIDER_TYPE = "telegram"
        const val REQUEST_TIMEOUT_MS = 60_000L
        const val GENERIC_ERROR = "TDLib request failed"
        const val COMMAND_FAILED = "Sign-in request failed. Check the value and try again."
    }
}

/** A TDLib error response; the message is kept for diagnostics but never logged. */
internal class TdRequestException(
    val code: Int,
    message: String,
) : Exception(message)
