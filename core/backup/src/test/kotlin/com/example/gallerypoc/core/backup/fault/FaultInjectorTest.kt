package com.example.gallerypoc.core.backup.fault

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.test.assertFailsWith

class FaultInjectorTest {
    private var killed = false
    private val injector = FaultInjector(killProcess = { killed = true })

    @Test
    fun `parses delay specs with and without an argument`() {
        assertTrue(injector.install("DURING_DOWNLOAD:DELAY:250"))
        assertEquals(FaultAction.Delay(250), injector.activeRules.value[FaultPoint.DURING_DOWNLOAD])

        assertTrue(injector.install("DURING_DOWNLOAD:DELAY"))
        assertEquals(FaultAction.Delay(5_000), injector.activeRules.value[FaultPoint.DURING_DOWNLOAD])
    }

    @Test
    fun `parses emit error specs including flood wait seconds`() {
        assertTrue(injector.install("BEFORE_ACK_COMMIT:EMIT_ERROR:FLOOD_WAIT_90"))
        assertEquals(
            FaultAction.EmitError(FaultError.FloodWait(90)),
            injector.activeRules.value[FaultPoint.BEFORE_ACK_COMMIT],
        )

        assertTrue(injector.install("BEFORE_ACK_COMMIT:EMIT_ERROR:FLOOD_WAIT"))
        assertEquals(
            FaultAction.EmitError(FaultError.FloodWait(60)),
            injector.activeRules.value[FaultPoint.BEFORE_ACK_COMMIT],
        )

        assertTrue(injector.install("DURING_RESTORE_INSERT:EMIT_ERROR:NETWORK_DROP"))
        assertEquals(
            FaultAction.EmitError(FaultError.NetworkDrop),
            injector.activeRules.value[FaultPoint.DURING_RESTORE_INSERT],
        )
    }

    @Test
    fun `accepts lowercase point and action names`() {
        assertTrue(injector.install("after_staging_before_begin_upload:throw"))

        assertEquals(FaultAction.Throw, injector.activeRules.value[FaultPoint.AFTER_STAGING_BEFORE_BEGIN_UPLOAD])
    }

    @Test
    fun `rejects unknown or malformed specs without changing rules`() {
        injector.install(FaultPoint.DURING_DOWNLOAD, FaultAction.Delay(1))

        assertFalse(injector.install(""))
        assertFalse(injector.install("NOT_A_POINT:THROW"))
        assertFalse(injector.install("DURING_DOWNLOAD:NOT_AN_ACTION"))
        assertFalse(injector.install("DURING_DOWNLOAD:KILL_PROCESS:1"))
        assertFalse(injector.install("DURING_DOWNLOAD:DELAY:soon"))
        assertFalse(injector.install("DURING_DOWNLOAD:DELAY:-1"))
        assertFalse(injector.install("DURING_DOWNLOAD:EMIT_ERROR"))
        assertFalse(injector.install("DURING_DOWNLOAD:EMIT_ERROR:UNKNOWN_ERROR"))
        assertFalse(injector.install("DURING_DOWNLOAD:EMIT_ERROR:FLOOD_WAIT_x"))

        assertEquals(
            mapOf(FaultPoint.DURING_DOWNLOAD to FaultAction.Delay(1)),
            injector.activeRules.value,
        )
    }

    @Test
    fun `throws a typed error only at the configured point`() = runBlocking<Unit> {
        injector.install("BEFORE_ACK_COMMIT:EMIT_ERROR:AUTH_LOST")

        injector.trigger(FaultPoint.DURING_DOWNLOAD)

        val injected = assertFailsWith<InjectedFaultException> {
            injector.trigger(FaultPoint.BEFORE_ACK_COMMIT)
        }
        assertEquals(FaultPoint.BEFORE_ACK_COMMIT, injected.point)
        assertEquals(FaultError.AuthLost, injected.faultError)
        val error = FaultError.AuthLost.toProviderError()
        assertNull(error.code)
        assertEquals(com.example.gallerypoc.core.model.ProviderErrorKind.AUTHORIZATION, error.kind)
    }

    @Test
    fun `throw action has no typed provider error`() = runBlocking<Unit> {
        injector.install(FaultPoint.AFTER_TD_SEND_BEFORE_DB_COMMIT, FaultAction.Throw)

        val injected = assertFailsWith<InjectedFaultException> {
            injector.trigger(FaultPoint.AFTER_TD_SEND_BEFORE_DB_COMMIT)
        }
        assertNull(injected.faultError)
    }

    @Test
    fun `kill action delegates to the injected killer`() = runBlocking<Unit> {
        injector.install(FaultPoint.AFTER_BEGIN_UPLOAD_BEFORE_SEND, FaultAction.KillProcess)

        injector.trigger(FaultPoint.AFTER_BEGIN_UPLOAD_BEFORE_SEND)

        assertTrue(killed)
    }

    @Test
    fun `clear removes every rule`() = runBlocking<Unit> {
        injector.install("DURING_DOWNLOAD:THROW")
        injector.clear()

        assertTrue(injector.activeRules.value.isEmpty())
        injector.trigger(FaultPoint.DURING_DOWNLOAD)
    }
}
