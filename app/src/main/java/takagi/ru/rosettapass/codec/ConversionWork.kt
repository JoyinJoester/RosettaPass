package takagi.ru.rosettapass.codec

import java.util.concurrent.CancellationException

/** Scoped checkpoints for synchronous codecs; no coroutine or Android dependency in their APIs. */
object ConversionWork {
    private val cancellation = ThreadLocal<(() -> Unit)?>()

    fun checkpoint() {
        cancellation.get()?.invoke()
        if (Thread.currentThread().isInterrupted) throw CancellationException("Conversion cancelled")
    }

    fun <T> run(checkCancelled: () -> Unit, block: () -> T): T {
        val previous = cancellation.get()
        cancellation.set(checkCancelled)
        return try { checkpoint(); block() } finally { cancellation.set(previous) }
    }
}
