package com.example.gallerypoc.provider.telegram

import com.example.gallerypoc.core.backup.provider.AuthorizationStep
import com.example.gallerypoc.core.backup.provider.ProviderAuthState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Drives the fake gateway through the same calls the harness makes, proving the neutral auth
 * contract before the live T0-2 run (PRD §12).
 */
class FakeTdGatewayAuthFlowTest {
    @Test
    fun phoneCodePasswordReadySequence() = runBlocking {
        val gateway = FakeTdGateway()
        val phone = "9996600000"

        gateway.setAuthState(ProviderAuthState.NeedsAuthorization(AuthorizationStep.PHONE))
        gateway.submitPhone(phone)
        assertEquals(listOf(phone), gateway.submittedPhones)

        gateway.setAuthState(ProviderAuthState.NeedsAuthorization(AuthorizationStep.CODE))
        gateway.submitCode("12345")
        assertEquals(listOf("12345"), gateway.submittedCodes)

        gateway.setAuthState(ProviderAuthState.NeedsAuthorization(AuthorizationStep.PASSWORD))
        gateway.submitPassword("hunter2")
        assertEquals(listOf("hunter2"), gateway.submittedPasswords)

        gateway.setAuthState(ProviderAuthState.Ready)
        assertEquals(ProviderAuthState.Ready, gateway.authState.value)
        assertEquals(1L, gateway.account.value?.userId)
    }

    @Test
    fun logoutBecomesSignedOut() = runBlocking {
        val gateway = FakeTdGateway()

        gateway.logOut()

        assertEquals(ProviderAuthState.SignedOut, gateway.authState.value)
    }

    @Test
    fun emailStepsNeverTouchThePhoneFlow() = runBlocking {
        val gateway = FakeTdGateway()

        gateway.setAuthState(ProviderAuthState.NeedsAuthorization(AuthorizationStep.EMAIL))
        gateway.submitEmail("owner@example.invalid")
        gateway.setAuthState(ProviderAuthState.NeedsAuthorization(AuthorizationStep.EMAIL_CODE))
        gateway.submitEmailCode("654321")

        assertEquals(listOf("owner@example.invalid"), gateway.submittedEmails)
        assertEquals(listOf("654321"), gateway.submittedCodes)
        assertEquals(emptyList<String>(), gateway.submittedPhones)
    }
}
