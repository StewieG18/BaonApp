package ph.baon.tracker

import android.app.Application
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File
import java.util.UUID

data class Notice(val text: String, val expenseId: Long? = null)

class TrackerModel(app: Application) : AndroidViewModel(app) {
    val page = androidx.compose.runtime.mutableStateOf<Page?>(null)
    private val db = BaonDb.get(app)
    private val clock = flow {
        while (true) {
            emit(today())
            delay(10_000)
        }
    }.distinctUntilChanged()
    @OptIn(ExperimentalCoroutinesApi::class)
    val state = clock.flatMapLatest { db.watch(it) }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val message = MutableStateFlow<Notice?>(null)
    fun inform(text: String) { message.value = Notice(text) }

    val busy = MutableStateFlow(false)

    fun save(after: () -> Unit, change: suspend Books.() -> Unit) =
        write({ after() }, change)

    fun addExpense(label: String, amount: Long, after: () -> Unit, insert: suspend Books.() -> Long) {
        write({ id ->
            after()
            message.value = Notice("Added $label · ${amount.php()}", id)
        }, insert)
    }

    fun undo(id: Long, after: () -> Unit = {}) {
        write({ removed ->
            after()
            inform(if (removed == null) "Expense already removed." else "Removed ${removed.amount.php()} expense.")
        }) {
            val removed = undoExpense(id)
            // Room has committed the removal. Only the app's private copy is ours.
            removed?.receipt?.let { getApplication<Application>().deleteFile(it) }
            removed
        }
    }

    private fun <T> write(after: (T) -> Unit, change: suspend Books.() -> T) {
        if (!busy.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { db.books().change() }
                after(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                inform((e as? IllegalArgumentException)?.message ?: "Could not save. Check storage and try again.")
            } finally {
                busy.value = false
            }
        }
    }

    suspend fun Books.record(item: Expense, uri: Uri?): Long {
        if (uri == null) return expense(item)
        val app = getApplication<Application>()
        val file = File(app.filesDir, UUID.randomUUID().toString())
        try {
            requireNotNull(app.contentResolver.openInputStream(uri)).use { input ->
                file.outputStream().use { output ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        val size = input.read(buffer)
                        if (size < 0) break
                        output.write(buffer, 0, size)
                        require(file.length() <= 25_000_000) { "Choose a photo under 25 MB." }
                    }
                }
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Choose a valid photo." }
            return expense(item.copy(receipt = file.name))
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }
}
