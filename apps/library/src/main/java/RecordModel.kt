package ua.olex.library

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ua.olex.family.Load
import ua.olex.library.core.Item
import ua.olex.library.core.Library

/**
 * The record for the screens: the items as a [Load], and [run] for every change. The database is opened on first use
 * and touched by one change at a time, off the main thread ([io]); the screens see the items after each change.
 */
class RecordModel(private val open: () -> Library, private val io: CoroutineContext, private val scope: CoroutineScope) {
    var items: Load<List<Item>> by mutableStateOf(Load.Loading)
        private set

    private val lock = Mutex()
    private var library: Library? = null

    fun refresh() = run({ }) { }

    /** Runs [change] on the record, then hands its result (or what went wrong) to [done] on the caller's thread. */
    fun <T> run(change: Library.() -> T, done: (Result<T>) -> Unit = {}) {
        scope.launch {
            val result = withContext(io) {
                lock.withLock {
                    runCatching {
                        val record = library ?: open().also { library = it }
                        val value = record.change()
                        value to record.items()
                    }
                }
            }
            result.onSuccess { items = Load.Ready(it.second) }
            result.onFailure { if (items !is Load.Ready) items = Load.Failed(it.message ?: "The record could not be opened", ::refresh) }
            done(result.map { it.first })
        }
    }
}
