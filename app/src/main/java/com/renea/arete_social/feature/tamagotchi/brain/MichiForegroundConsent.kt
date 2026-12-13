package com.renea.arete_social.feature.tamagotchi.brain

import java.util.concurrent.atomic.AtomicBoolean

/** One explicitly opened foreground UI session. Revocation is irreversible, including on timeout. */
internal class MichiForegroundConsent(private val elapsed: () -> Long) : AutoCloseable {
    private val started = elapsed()
    private val revoked = AtomicBoolean(false)
    fun live(): Boolean {
        val now = elapsed()
        if (started < 0 || now < started || now - started >= 120_000L) close()
        return !revoked.get()
    }
    override fun close() { revoked.set(true) }
}
