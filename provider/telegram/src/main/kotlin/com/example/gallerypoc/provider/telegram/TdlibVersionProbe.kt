package com.example.gallerypoc.provider.telegram

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Loads libtdjni and asks TDLib for its own version. No credentials or network are needed. */
class TdlibVersionProbe {
    suspend fun readVersion(): String = withContext(Dispatchers.IO) {
        val latch = CountDownLatch(1)
        val version = AtomicReference<String>()
        val client = Client.create({ _: TdApi.Object -> }, null, null)
        try {
            client.send(TdApi.GetOption("version")) { result ->
                version.set(
                    when (result) {
                        is TdApi.OptionValueString -> result.value
                        is TdApi.OptionValueInteger -> result.value.toString()
                        is TdApi.OptionValueBoolean -> result.value.toString()
                        is TdApi.Error -> "TDLib error ${result.code}: ${result.message}"
                        else -> result.toString()
                    },
                )
                latch.countDown()
            }
            check(latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                "TDLib did not return the version within ${TIMEOUT_SECONDS}s"
            }
            val text = version.get() ?: error("TDLib returned an empty version")
            check(!text.startsWith("TDLib error")) { text }
            text
        } finally {
            client.send(TdApi.Close(), null)
        }
    }

    private companion object {
        private const val TIMEOUT_SECONDS = 15L
    }
}
