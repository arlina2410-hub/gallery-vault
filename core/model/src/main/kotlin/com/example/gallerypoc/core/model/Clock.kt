package com.example.gallerypoc.core.model

/**
 * All timestamps are UTC epoch milliseconds, read through an injected Clock.
 */
fun interface Clock {
    fun nowMs(): Long
}

/**
 * Production clock. The only place in the codebase that reads the process wall clock.
 */
object SystemClock : Clock {
    override fun nowMs(): Long = System.currentTimeMillis()
}

/**
 * Deterministic clock for tests; time only moves when the test moves it.
 */
class FakeClock(private var currentMs: Long = 0L) : Clock {
    override fun nowMs(): Long = currentMs

    fun setTo(ms: Long) {
        currentMs = ms
    }

    fun advanceBy(deltaMs: Long) {
        require(deltaMs >= 0) { "deltaMs must be non-negative" }
        currentMs += deltaMs
    }
}
