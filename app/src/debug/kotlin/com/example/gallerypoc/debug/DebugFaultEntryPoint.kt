package com.example.gallerypoc.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.gallerypoc.core.backup.fault.FaultAction
import com.example.gallerypoc.core.backup.fault.FaultInjector
import com.example.gallerypoc.core.backup.fault.FaultPoint
import kotlinx.coroutines.flow.StateFlow

/**
 * Debug-only fault injection entry point (PRD §4.3, §12). The debug panel hook is [rules];
 * adb drives it with:
 *
 * `adb shell am broadcast -a com.example.gallerypoc.DEBUG_FAULT --es fault POINT:ACTION[:arg]`
 */
object DebugFaultEntryPoint {
    val injector: FaultInjector = FaultInjector()

    val rules: StateFlow<Map<FaultPoint, FaultAction>> get() = injector.activeRules

    fun apply(spec: String): Boolean = injector.install(spec)

    fun clear() = injector.clear()
}

/** Debug-only receiver so `adb` can configure [DebugFaultEntryPoint]. Never present in release. */
class DebugFaultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val spec = intent.getStringExtra(EXTRA_FAULT) ?: return
        DebugFaultEntryPoint.apply(spec)
    }

    companion object {
        const val ACTION = "com.example.gallerypoc.DEBUG_FAULT"
        const val EXTRA_FAULT = "fault"
    }
}
