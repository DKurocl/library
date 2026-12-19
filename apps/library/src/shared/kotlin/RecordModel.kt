package ua.olex.library

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ua.olex.family.Load
import ua.olex.library.core.Item
import ua.olex.library.core.Library
import ua.olex.library.core.RecordAccess

/** The record opened on first use and used by one caller at a time: the screens, sync and background work share it. */
class LazyRecord(private val open: () -> Library) : RecordAccess {
    private var library: Library? = null

    @Synchronized
    override fun <T> use(block: Library.() -> T): T = (library ?: open().also { library = it }).block()
}

/**
 * The record for the screens: the items as a [Load], and [run] for every change. Changes run off the main thread
 * ([io]), one at a time through [record]; the screens see the items after each change.
 */
class RecordModel(private val record: RecordAccess, private val io: CoroutineContext, private val scope: CoroutineScope) {
    var items: Load<List<Item>> by mutableStateOf(Load.Loading)
        private set

    /** Called after each change made through [run], so sync can follow an edit. */
    var onEdit: () -> Unit = {}

    /** Reads the items again, after something other than the screens (a sync) changed the record. */
    fun refresh() = run({ }, edit = false) { }

    /** Runs [change] on the record, then hands its result (or what went wrong) to [done] on the caller's thread. */
    fun <T> run(change: Library.() -> T, done: (Result<T>) -> Unit = {}) = run(change, edit = true, done)

    private fun <T> run(change: Library.() -> T, edit: Boolean, done: (Result<T>) -> Unit) {
        scope.launch {
            val result = withContext(io) {
                runCatching { record.use { change() to items() } }
            }
            result.onSuccess { items = Load.Ready(it.second) }
            result.onFailure { if (items !is Load.Ready) items = Load.Failed(it.message ?: "The record could not be opened", ::refresh) }
            if (edit && result.isSuccess) onEdit()
            done(result.map { it.first })
        }
    }
}
