package com.example.gallerypoc.core.backup.fault

import android.os.Process
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Debug-only fault injection (PRD §4.3, §12). Configured by the debug panel or by
 * `adb shell am broadcast -a com.example.gallerypoc.DEBUG_FAULT --es fault POINT:ACTION[:arg]`.
 *
 * This class is compiled only into debug variants; release variants get the no-op in `src/release`.
 */
class FaultInjector(
    private val killProcess: () -> Unit = { Process.killProcess(Process.myPid()) },
) {
    private val rules = MutableStateFlow<Map<FaultPoint, FaultAction>>(emptyMap())

    val activeRules: StateFlow<Map<FaultPoint, FaultAction>> = rules.asStateFlow()

    /** Accepts `POINT:ACTION[:arg]`; returns false for an unknown point, action or argument. */
    fun install(spec: String): Boolean {
        val rule = FaultSpec.parse(spec) ?: return false
        rules.update { it + (rule.point to rule.action) }
        return true
    }

    fun install(point: FaultPoint, action: FaultAction) {
        rules.update { it + (point to action) }
    }

    fun clear() {
        rules.value = emptyMap()
    }

    fun clear(point: FaultPoint) {
        rules.update { it - point }
    }

    suspend fun trigger(point: FaultPoint) {
        when (val action = rules.value[point] ?: return) {
            FaultAction.KillProcess -> killProcess()
            FaultAction.Throw -> throw InjectedFaultException(point, faultError = null)
            is FaultAction.Delay -> delay(action.millis)
            is FaultAction.EmitError -> throw InjectedFaultException(point, action.error)
        }
    }
}

private data class FaultRule(val point: FaultPoint, val action: FaultAction)

/** Parser for the adb/debug-panel spec `POINT:ACTION[:arg]`. */
private object FaultSpec {
    private const val DEFAULT_DELAY_MS = 5_000L
    private const val DEFAULT_FLOOD_WAIT_SECONDS = 60L

    fun parse(spec: String): FaultRule? {
        val parts = spec.trim().split(':')
        if (parts.size !in 2..3) return null
        val point = FaultPoint.values().firstOrNull { it.name == parts[0].uppercase() } ?: return null
        val argument = parts.getOrNull(2)?.takeIf { it.isNotBlank() }
        val action = when (parts[1].uppercase()) {
            "KILL_PROCESS" -> {
                if (argument != null) return null
                FaultAction.KillProcess
            }
            "THROW" -> {
                if (argument != null) return null
                FaultAction.Throw
            }
            "DELAY" -> {
                val millis = if (argument == null) {
                    DEFAULT_DELAY_MS
                } else {
                    argument.toLongOrNull()?.takeIf { it >= 0 } ?: return null
                }
                FaultAction.Delay(millis)
            }
            "EMIT_ERROR" -> {
                val error = parseError(argument ?: return null) ?: return null
                FaultAction.EmitError(error)
            }
            else -> return null
        }
        return FaultRule(point, action)
    }

    private fun parseError(argument: String): FaultError? {
        val normalized = argument.uppercase()
        return when {
            normalized == "AUTH_LOST" -> FaultError.AuthLost
            normalized == "FILE_TOO_BIG" -> FaultError.FileTooBig
            normalized == "NETWORK_DROP" -> FaultError.NetworkDrop
            normalized == "FLOOD_WAIT" -> FaultError.FloodWait(DEFAULT_FLOOD_WAIT_SECONDS)
            normalized.startsWith("FLOOD_WAIT_") -> normalized
                .removePrefix("FLOOD_WAIT_")
                .toLongOrNull()
                ?.takeIf { it >= 0 }
                ?.let(FaultError::FloodWait)
            else -> null
        }
    }
}
