package com.example.gallerypoc.provider.telegram

import com.example.gallerypoc.core.backup.provider.AuthorizationStep
import com.example.gallerypoc.core.backup.provider.ProviderAuthState

/**
 * Internal stage extracted from `TdApi.AuthorizationState`. Kept free of TDLib types so the
 * mapping table runs as a plain JVM test.
 */
internal enum class TdAuthStage {
    WAIT_TDLIB_PARAMETERS,
    WAIT_PHONE_NUMBER,
    WAIT_EMAIL_ADDRESS,
    WAIT_EMAIL_CODE,
    WAIT_CODE,
    WAIT_PASSWORD,
    WAIT_OTHER_DEVICE_CONFIRMATION,
    WAIT_REGISTRATION,
    WAIT_PREMIUM_PURCHASE,
    READY,
    LOGGING_OUT,
    CLOSING,
    CLOSED,
    OTHER,
}

/**
 * Maps TDLib authorization stages to the provider-neutral state (PRD §8.1). Leaving Ready for
 * LoggingOut/Closed becomes [ProviderAuthState.SignedOut]; the backup engine turns that into its
 * own `AUTH_REQUIRED` state (G23), while the provider keeps the neutral vocabulary.
 */
internal class TdAuthStateMapper {
    private var everReady = false

    /** True once TDLib reached Ready in this process; used to distinguish session loss. */
    val hasBeenReady: Boolean get() = everReady

    fun map(stage: TdAuthStage): ProviderAuthState {
        if (stage == TdAuthStage.READY) everReady = true
        return when (stage) {
            TdAuthStage.WAIT_PHONE_NUMBER -> auth(AuthorizationStep.PHONE)
            TdAuthStage.WAIT_EMAIL_ADDRESS -> auth(AuthorizationStep.EMAIL)
            TdAuthStage.WAIT_EMAIL_CODE -> auth(AuthorizationStep.EMAIL_CODE)
            TdAuthStage.WAIT_CODE -> auth(AuthorizationStep.CODE)
            TdAuthStage.WAIT_PASSWORD -> auth(AuthorizationStep.PASSWORD)
            TdAuthStage.READY -> ProviderAuthState.Ready
            TdAuthStage.LOGGING_OUT,
            TdAuthStage.CLOSING,
            TdAuthStage.CLOSED,
            -> ProviderAuthState.SignedOut

            TdAuthStage.WAIT_TDLIB_PARAMETERS,
            TdAuthStage.WAIT_OTHER_DEVICE_CONFIRMATION,
            TdAuthStage.WAIT_REGISTRATION,
            TdAuthStage.WAIT_PREMIUM_PURCHASE,
            TdAuthStage.OTHER,
            -> auth(AuthorizationStep.OTHER)
        }
    }

    private fun auth(step: AuthorizationStep): ProviderAuthState =
        ProviderAuthState.NeedsAuthorization(step)
}
