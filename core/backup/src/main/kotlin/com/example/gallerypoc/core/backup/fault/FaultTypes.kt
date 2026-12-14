package com.example.gallerypoc.core.backup.fault

import com.example.gallerypoc.core.model.ProviderError
import com.example.gallerypoc.core.model.ProviderErrorKind

/** Named kill/corruption points from PRD §12. */
enum class FaultPoint {
    AFTER_STAGING_BEFORE_BEGIN_UPLOAD,
    AFTER_BEGIN_UPLOAD_BEFORE_SEND,
    AFTER_TD_SEND_BEFORE_DB_COMMIT,
    BEFORE_ACK_COMMIT,
    DURING_DOWNLOAD,
    DURING_RESTORE_INSERT,
}

/** Actions from PRD §4.3. */
sealed interface FaultAction {
    data object KillProcess : FaultAction

    data object Throw : FaultAction

    data class Delay(val millis: Long) : FaultAction

    data class EmitError(val error: FaultError) : FaultAction
}

/** Errors the injector can emit because real ones cannot be forced on demand (PRD §12). */
sealed class FaultError(val message: String) {
    data class FloodWait(val seconds: Long) : FaultError("FLOOD_WAIT_$seconds")

    data object AuthLost : FaultError("AUTH_LOST")

    data object FileTooBig : FaultError("FILE_TOO_BIG")

    data object NetworkDrop : FaultError("NETWORK_DROP")
}

/** Maps an injected error onto the provider-neutral error the engine already classifies (PRD §8.4). */
fun FaultError.toProviderError(): ProviderError = when (this) {
    is FaultError.FloodWait -> ProviderError(code = 429, message = message, kind = ProviderErrorKind.API)
    FaultError.AuthLost -> ProviderError(code = null, message = message, kind = ProviderErrorKind.AUTHORIZATION)
    FaultError.FileTooBig -> ProviderError(code = 400, message = message, kind = ProviderErrorKind.API)
    FaultError.NetworkDrop -> ProviderError(code = null, message = message, kind = ProviderErrorKind.NETWORK)
}

/** A generic injected fault carries no typed error; classify it as unattributable. */
fun InjectedFaultException.toProviderError(): ProviderError =
    faultError?.toProviderError()
        ?: ProviderError(code = null, message = "INJECTED_FAULT", kind = ProviderErrorKind.UNKNOWN)

/**
 * Thrown by [FaultInjector.trigger] for THROW and EMIT_ERROR. A null [faultError] marks a
 * generic injected bug; otherwise callers may map it with [toProviderError].
 */
class InjectedFaultException(
    val point: FaultPoint,
    val faultError: FaultError?,
    cause: Throwable? = null,
) : RuntimeException("Injected fault at $point", cause)
