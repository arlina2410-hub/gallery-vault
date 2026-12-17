package com.example.gallerypoc

import android.os.StrictMode

/** Debug-only StrictMode: surfaces main-thread disk/network and leaked closeables in logcat. */
internal fun installVariantStrictMode() {
    StrictMode.setThreadPolicy(
        StrictMode.ThreadPolicy.Builder()
            .detectDiskReads()
            .detectDiskWrites()
            .detectNetwork()
            .penaltyLog()
            .build(),
    )
    StrictMode.setVmPolicy(
        StrictMode.VmPolicy.Builder()
            .detectLeakedClosableObjects()
            .penaltyLog()
            .build(),
    )
}
