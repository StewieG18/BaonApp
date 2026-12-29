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

    val message = MutableStateFlow<String?>(null)
    val busy = MutableStateFlow(false)

    fun save(after: () -> Unit, change: suspend Books.() -> Unit) {
        if (!busy.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { db.books().change() }
                after()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message.value = if (e is IllegalArgumentException) e.message else "Could not save. Check storage and try again."
            } finally {
                busy.value = false
            }
        }
    }

    suspend fun Books.record(item: Expense, uri: Uri?) {
        if (uri == null) {
            expense(item)
            return
        }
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
            expense(item.copy(receipt = file.name))
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }
}
