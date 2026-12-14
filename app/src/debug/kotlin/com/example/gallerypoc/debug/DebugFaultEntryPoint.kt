package com.example.gallerypoc.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.gallerypoc.GalleryVaultApp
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
    /** The injector the upload/restore engines actually use; one instance per process. */
    fun injector(context: Context): FaultInjector =
        (context.applicationContext as GalleryVaultApp).faultInjector

    fun rules(context: Context): StateFlow<Map<FaultPoint, FaultAction>> =
        injector(context).activeRules

    fun apply(context: Context, spec: String): Boolean = injector(context).install(spec)

    fun clear(context: Context) = injector(context).clear()
}

/** Debug-only receiver so `adb` can configure [DebugFaultEntryPoint]. Never present in release. */
class DebugFaultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val spec = intent.getStringExtra(EXTRA_FAULT) ?: return
        DebugFaultEntryPoint.apply(context, spec)
    }

    companion object {
        const val ACTION = "com.example.gallerypoc.DEBUG_FAULT"
        const val EXTRA_FAULT = "fault"
    }
}
