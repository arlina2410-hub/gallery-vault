package com.example.gallerypoc.provider.telegram

import android.content.Context
import android.os.Build
import com.example.gallerypoc.core.backup.codec.CaptionV1Codec
import com.example.gallerypoc.core.backup.provider.AuthorizationStep
import com.example.gallerypoc.core.backup.provider.ProviderAuthState
import com.example.gallerypoc.core.backup.provider.ProviderException
import com.example.gallerypoc.core.backup.provider.ReconciliationSource
import com.example.gallerypoc.core.model.BackupTargetRegistrar
import com.example.gallerypoc.core.model.DestinationType
import com.example.gallerypoc.core.model.ProviderError
import com.example.gallerypoc.core.model.ProviderErrorKind
import com.example.gallerypoc.core.model.RemoteRef
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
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
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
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
    // Replay keeps an early ack/failure available to a collector that subscribes just after sendMessage.
    private val updateFlow = MutableSharedFlow<TdGatewayUpdate>(
        replay = UPDATE_REPLAY,
        extraBufferCapacity = 64,
    )
    private val keyStore = TdDatabaseKeyStore(appContext)
    private val directories = tdlibDirectories(appContext.filesDir, config.useTestDc)

    /** TDLib upload file id per tx, so `updateFile` progress can be attributed to the item. */
    private val uploadFileIdByTx = ConcurrentHashMap<String, Int>()
    private val uploadTxByFileId = ConcurrentHashMap<Int, String>()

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

    /** Read path for index rebuild, cloud thumbnails, the existence audit and verified restore. */
    val backupProvider: TelegramBackupStorageProvider by lazy {
        TelegramBackupStorageProvider(gateway, RemoteIndexScanner(gateway))
    }

    /** PRD §8.6 reconciliation over the live TDLib message store. */
    fun reconciliationSource(): ReconciliationSource =
        TdGatewayReconciliationSource(gateway, chatId = { accountFlow.value?.savedMessagesChatId })

    /** Harness debug action: one count per SHA-256 in the destination chat (null when not ready). */
    suspend fun countRemoteMessagesBySha256(): Map<String, Int> {
        val chatId = accountFlow.value?.savedMessagesChatId ?: return emptyMap()
        return TdGatewayReconciliationSource(gateway, chatId = { chatId }).countBySha256()
    }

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

    /** Re-registers the Saved Messages target after Room was wiped while already authorized. */
    suspend fun refreshAuthorizedAccount() {
        if (auth.value is ProviderAuthState.Ready) loadAuthorizedAccount()
    }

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
            is TdApi.UpdateMessageSendSucceeded -> handleSendSucceeded(update.message)
            is TdApi.UpdateMessageSendFailed -> handleSendFailed(update.message, update.error)
            is TdApi.UpdateFile -> handleFileUpdated(update.file)
            else -> Unit
        }
    }

    private fun handleFileUpdated(file: TdApi.File) {
        val txId = uploadTxByFileId[file.id] ?: return
        val uploaded = file.remote.uploadedSize
        if (uploaded <= 0) return
        val total = if (file.expectedSize > 0) file.expectedSize else file.size
        updateFlow.tryEmit(TdGatewayUpdate.Progress(txId, uploaded, total))
    }

    private fun handleSendSucceeded(message: TdApi.Message) {
        val txId = message.captionTxId() ?: return
        forgetUploadFile(txId, message)
        val document = message.content as? TdApi.MessageDocument ?: return
        updateFlow.tryEmit(
            TdGatewayUpdate.SendSucceeded(
                clientTxId = txId,
                remoteRef = RemoteRef(
                    messageId = message.id,
                    fileUniqueId = document.document.document.remote.uniqueId,
                    thumbUniqueId = document.document.thumbnail?.file?.remote?.uniqueId,
                ),
            ),
        )
    }

    private fun handleSendFailed(message: TdApi.Message, error: TdApi.Error) {
        val txId = message.captionTxId() ?: return
        forgetUploadFile(txId, message)
        updateFlow.tryEmit(
            TdGatewayUpdate.SendFailed(
                clientTxId = txId,
                error = ProviderError(
                    code = error.code,
                    // PRD §8.4: a session loss is a bulk event, never a per-item retry.
                    message = error.message,
                    kind = if (error.code == 401) {
                        ProviderErrorKind.AUTHORIZATION
                    } else {
                        ProviderErrorKind.API
                    },
                ),
            ),
        )
    }

    private fun TdApi.Message.captionTxId(): String? =
        (content as? TdApi.MessageDocument)?.caption?.text
            ?.let(CaptionV1Codec::decode)
            ?.txId

    private fun forgetUploadFile(txId: String, message: TdApi.Message) {
        val fileId = (message.content as? TdApi.MessageDocument)?.document?.document?.id
        if (fileId != null) uploadTxByFileId.remove(fileId)
        uploadFileIdByTx.remove(txId)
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

        override suspend fun send(request: TdSendRequest): TdSendHandle {
            val chatId = accountFlow.value?.savedMessagesChatId
                ?: throw ProviderException(
                    ProviderError(401, "AUTH_REQUIRED", ProviderErrorKind.AUTHORIZATION),
                )
            val thumbnail = request.thumbnailPath?.let {
                TdApi.InputThumbnail(
                    TdApi.InputFileLocal(it),
                    request.thumbnailWidth,
                    request.thumbnailHeight,
                )
            }
            val document = TdApi.InputDocument(
                TdApi.InputFileLocal(request.documentPath),
                thumbnail,
                true,
            )
            val content = TdApi.InputMessageDocument(
                document,
                TdApi.FormattedText(request.caption, emptyArray()),
            )
            // PRD §8.2: no notification, no ownership transfer, no type detection.
            val options = TdApi.MessageSendOptions(
                null,
                true,
                false,
                false,
                false,
                0L,
                false,
                null,
                0L,
                0,
                false,
            )
            val message = providerRequest(
                TdApi.SendMessage(chatId, null, null, options, null, content),
            ) as TdApi.Message
            val fileId = (message.content as? TdApi.MessageDocument)?.document?.document?.id
                ?: 0
            if (fileId != 0) {
                uploadFileIdByTx[request.clientTxId] = fileId
                uploadTxByFileId[fileId] = request.clientTxId
            }
            return TdSendHandle(request.clientTxId, message.id)
        }

        override suspend fun searchChatMessages(
            chatId: Long,
            query: String,
            fromMessageId: Long,
            limit: Int,
        ): TdMessagePage {
            val found = providerRequest(
                TdApi.SearchChatMessages(
                    chatId,
                    null,
                    query,
                    null,
                    fromMessageId,
                    0,
                    limit,
                    TdApi.SearchMessagesFilterDocument(),
                ),
            ) as TdApi.FoundChatMessages
            return TdMessagePage(
                messages = found.messages.map { it.toTdMessage() },
                nextFromMessageId = found.nextFromMessageId,
            )
        }

        override suspend fun getChatHistory(
            chatId: Long,
            fromMessageId: Long,
            limit: Int,
            onlyLocal: Boolean,
        ): TdMessagePage {
            val page = providerRequest(
                TdApi.GetChatHistory(chatId, fromMessageId, 0, limit, onlyLocal),
            ) as TdApi.Messages
            val messages = page.messages.map { it.toTdMessage() }
            // GetChatHistory has no cursor: a full page means "continue below the last message".
            val next = if (limit > 0 && messages.size >= limit) messages.last().messageId else 0L
            return TdMessagePage(messages = messages, nextFromMessageId = next)
        }

        override suspend fun getMessages(
            chatId: Long,
            messageIds: List<Long>,
        ): List<TdMessage?> {
            if (messageIds.isEmpty()) return emptyList()
            val page = providerRequest(
                TdApi.GetMessages(chatId, messageIds.toLongArray()),
            ) as TdApi.Messages
            // The vector keeps request order and may contain null for deleted messages (G22).
            return messageIds.indices.map { index ->
                page.messages.getOrNull(index)?.toTdMessage()
            }
        }

        override suspend fun deleteMessages(chatId: Long, messageIds: List<Long>) {
            if (messageIds.isEmpty()) return
            providerRequest(TdApi.DeleteMessages(chatId, messageIds.toLongArray(), true))
        }

        override suspend fun downloadMessageOriginal(
            messageId: Long,
            dest: File,
            onProgress: (bytesDownloaded: Long) -> Unit,
        ) {
            val document = documentFor(messageId)
            downloadTo(document.document, dest, onProgress)
        }

        override suspend fun downloadMessageThumbnail(messageId: Long, dest: File) {
            val document = documentFor(messageId)
            val thumbnail = document.thumbnail
                ?: throw ProviderException(
                    ProviderError(404, "remote thumbnail missing", ProviderErrorKind.API),
                )
            downloadTo(thumbnail.file, dest, onProgress = null)
        }

        /** Re-resolves the TDLib file id from the durable message id (PRD §8.5). */
        private suspend fun documentFor(messageId: Long): TdApi.Document {
            val chatId = accountFlow.value?.savedMessagesChatId ?: throw ProviderException(
                ProviderError(401, "AUTH_REQUIRED", ProviderErrorKind.AUTHORIZATION),
            )
            val message = providerRequest(TdApi.GetMessage(chatId, messageId)) as TdApi.Message
            return (message.content as? TdApi.MessageDocument)?.document
                ?: throw ProviderException(
                    ProviderError(404, "remote document missing", ProviderErrorKind.API),
                )
        }

        private suspend fun downloadTo(
            file: TdApi.File,
            dest: File,
            onProgress: ((Long) -> Unit)?,
        ) {
            providerRequest(TdApi.DownloadFile(file.id, DOWNLOAD_PRIORITY, 0L, 0L, false))
            try {
                withTimeout(DOWNLOAD_TIMEOUT_MS) {
                    while (true) {
                        val current = providerRequest(TdApi.GetFile(file.id)) as TdApi.File
                        if (current.local.isDownloadingCompleted) {
                            val source = File(current.local.path)
                            if (!source.isFile) {
                                throw IOException("downloaded file is missing")
                            }
                            dest.parentFile?.mkdirs()
                            source.copyTo(dest, overwrite = true)
                            onProgress?.invoke(dest.length())
                            return@withTimeout
                        }
                        delay(DOWNLOAD_POLL_MS)
                    }
                }
            } catch (timeout: TimeoutCancellationException) {
                throw ProviderException(
                    ProviderError(null, "TDLib download timed out", ProviderErrorKind.TIMEOUT),
                )
            }
        }

        private suspend fun providerRequest(function: TdApi.Function<*>): TdApi.Object = try {
            request(function).orThrow()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: TdRequestException) {
            throw ProviderException(
                ProviderError(error.code, error.message.orEmpty(), ProviderErrorKind.API),
            )
        } catch (_: TimeoutCancellationException) {
            throw ProviderException(
                ProviderError(null, "TDLib request timed out", ProviderErrorKind.TIMEOUT),
            )
        }

        private fun TdApi.Message.toTdMessage(): TdMessage {
            val contentDocument = content as? TdApi.MessageDocument
            val sending = when (val state = sendingState) {
                null -> TdSendingState.Sent
                is TdApi.MessageSendingStatePending -> TdSendingState.Pending
                is TdApi.MessageSendingStateFailed -> TdSendingState.Failed(state.retryAfter)
                else -> TdSendingState.Sent
            }
            val document = contentDocument?.document?.let { full ->
                TdDocument(
                    fileName = full.fileName,
                    mimeType = full.mimeType,
                    sizeBytes = full.document.size,
                    fileUniqueId = full.document.remote.uniqueId,
                    thumbnail = full.thumbnail?.let { thumbnail ->
                        TdThumbnail(
                            fileUniqueId = thumbnail.file.remote.uniqueId,
                            width = thumbnail.width,
                            height = thumbnail.height,
                        )
                    },
                )
            }
            return TdMessage(
                messageId = id,
                dateEpochSeconds = date.toLong(),
                sendingState = sending,
                caption = contentDocument?.caption?.text.orEmpty(),
                document = document,
            )
        }
    }

    private companion object {
        const val PROVIDER_TYPE = "telegram"
        const val REQUEST_TIMEOUT_MS = 60_000L
        const val DOWNLOAD_TIMEOUT_MS = 15 * 60_000L
        const val DOWNLOAD_POLL_MS = 200L
        const val DOWNLOAD_PRIORITY = 32
        const val UPDATE_REPLAY = 16
        const val GENERIC_ERROR = "TDLib request failed"
        const val COMMAND_FAILED = "Sign-in request failed. Check the value and try again."
    }
}

/** A TDLib error response; the message is kept for diagnostics but never logged. */
internal class TdRequestException(
    val code: Int,
    message: String,
) : Exception(message)
