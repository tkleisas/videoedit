package com.tkleisas.videoedit.media

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Ownership gate for one export job. A cancellation keeps the gate closed until
 * the cancelled job has released its encoder/muxer, preventing a restart from
 * racing cleanup.
 */
class ExportGate {
    private val busy = AtomicBoolean(false)

    val isBusy: Boolean get() = busy.get()

    fun tryStart(): Boolean = busy.compareAndSet(false, true)

    fun finish() {
        busy.set(false)
    }
}
