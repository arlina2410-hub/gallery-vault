package com.example.gallerypoc.core.backup.fault

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Release no-op. Fault injection is a debug-only tool (PRD §4.3, §12): no parsing, no rules,
 * no process kill and no delay logic is compiled into release builds.
 */
class FaultInjector {
    private val empty = MutableStateFlow<Map<FaultPoint, FaultAction>>(emptyMap())

    val activeRules: StateFlow<Map<FaultPoint, FaultAction>> = empty

    fun install(spec: String): Boolean = false

    fun install(point: FaultPoint, action: FaultAction) = Unit

    fun clear() = Unit

    fun clear(point: FaultPoint) = Unit

    suspend fun trigger(point: FaultPoint) = Unit
}
