package com.example.gallerypoc.provider.telegram

import org.drinkless.tdlib.TdApi

/** TDLib authorization classes present in the pinned schema (`docs/tdlib/td_api.tl`). */
internal fun TdApi.AuthorizationState.toAuthStage(): TdAuthStage = when (this) {
    is TdApi.AuthorizationStateWaitTdlibParameters -> TdAuthStage.WAIT_TDLIB_PARAMETERS
    is TdApi.AuthorizationStateWaitPhoneNumber -> TdAuthStage.WAIT_PHONE_NUMBER
    is TdApi.AuthorizationStateWaitEmailAddress -> TdAuthStage.WAIT_EMAIL_ADDRESS
    is TdApi.AuthorizationStateWaitEmailCode -> TdAuthStage.WAIT_EMAIL_CODE
    is TdApi.AuthorizationStateWaitCode -> TdAuthStage.WAIT_CODE
    is TdApi.AuthorizationStateWaitPassword -> TdAuthStage.WAIT_PASSWORD
    is TdApi.AuthorizationStateWaitOtherDeviceConfirmation -> TdAuthStage.WAIT_OTHER_DEVICE_CONFIRMATION
    is TdApi.AuthorizationStateWaitRegistration -> TdAuthStage.WAIT_REGISTRATION
    is TdApi.AuthorizationStateWaitPremiumPurchase -> TdAuthStage.WAIT_PREMIUM_PURCHASE
    is TdApi.AuthorizationStateReady -> TdAuthStage.READY
    is TdApi.AuthorizationStateLoggingOut -> TdAuthStage.LOGGING_OUT
    is TdApi.AuthorizationStateClosing -> TdAuthStage.CLOSING
    is TdApi.AuthorizationStateClosed -> TdAuthStage.CLOSED
    else -> TdAuthStage.OTHER
}
