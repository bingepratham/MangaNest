package com.example.manhwanest.data

import java.util.concurrent.atomic.AtomicInteger

/**
 * A tiny "something the tabs show may have changed" counter. Screens that can change your lists
 * (Detail, Reader, Player, Library) call [bump]; tabs remember the version they last loaded and
 * refresh on resume only when it moved (or after a while), instead of on every single resume.
 */
object Freshness {
    private val counter = AtomicInteger(0)

    @JvmStatic fun bump() { counter.incrementAndGet() }

    @JvmStatic fun version(): Int = counter.get()
}
