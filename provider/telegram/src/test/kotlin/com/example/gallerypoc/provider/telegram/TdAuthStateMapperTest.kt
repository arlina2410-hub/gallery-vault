package com.example.gallerypoc.provider.telegram

import com.example.gallerypoc.core.backup.provider.AuthorizationStep
import com.example.gallerypoc.core.backup.provider.ProviderAuthState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TdAuthStateMapperTest {
    private val mapper = TdAuthStateMapper()

    @Test
    fun mapsEveryAuthorizationStage() {
        val expected = mapOf(
            TdAuthStage.WAIT_TDLIB_PARAMETERS to ProviderAuthState.NeedsAuthorization(AuthorizationStep.OTHER),
            TdAuthStage.WAIT_PHONE_NUMBER to ProviderAuthState.NeedsAuthorization(AuthorizationStep.PHONE),
            TdAuthStage.WAIT_EMAIL_ADDRESS to ProviderAuthState.NeedsAuthorization(AuthorizationStep.EMAIL),
            TdAuthStage.WAIT_EMAIL_CODE to ProviderAuthState.NeedsAuthorization(AuthorizationStep.EMAIL_CODE),
            TdAuthStage.WAIT_CODE to ProviderAuthState.NeedsAuthorization(AuthorizationStep.CODE),
            TdAuthStage.WAIT_PASSWORD to ProviderAuthState.NeedsAuthorization(AuthorizationStep.PASSWORD),
            TdAuthStage.WAIT_OTHER_DEVICE_CONFIRMATION to ProviderAuthState.NeedsAuthorization(AuthorizationStep.OTHER),
            TdAuthStage.WAIT_REGISTRATION to ProviderAuthState.NeedsAuthorization(AuthorizationStep.OTHER),
            TdAuthStage.WAIT_PREMIUM_PURCHASE to ProviderAuthState.NeedsAuthorization(AuthorizationStep.OTHER),
            TdAuthStage.READY to ProviderAuthState.Ready,
            TdAuthStage.LOGGING_OUT to ProviderAuthState.SignedOut,
            TdAuthStage.CLOSING to ProviderAuthState.SignedOut,
            TdAuthStage.CLOSED to ProviderAuthState.SignedOut,
            TdAuthStage.OTHER to ProviderAuthState.NeedsAuthorization(AuthorizationStep.OTHER),
        )

        assertEquals(TdAuthStage.entries.toSet(), expected.keys)
        for ((stage, state) in expected) {
            assertEquals("stage $stage", state, mapper.map(stage))
        }
    }

    @Test
    fun loggingOutAfterReadyIsSignedOutAndRemembersTheSession() {
        assertFalse(mapper.hasBeenReady)
        assertEquals(ProviderAuthState.Ready, mapper.map(TdAuthStage.READY))
        assertTrue(mapper.hasBeenReady)
        assertEquals(ProviderAuthState.SignedOut, mapper.map(TdAuthStage.LOGGING_OUT))
        assertEquals(ProviderAuthState.SignedOut, mapper.map(TdAuthStage.CLOSED))
    }

    @Test
    fun closedBeforeReadyStillMapsToSignedOut() {
        assertEquals(ProviderAuthState.SignedOut, mapper.map(TdAuthStage.CLOSED))
        assertFalse(mapper.hasBeenReady)
    }
}
