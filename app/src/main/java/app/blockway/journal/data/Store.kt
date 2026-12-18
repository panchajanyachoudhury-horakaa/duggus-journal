package app.blockway.journal.data

import android.content.Context
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Single source of truth. State is kept in memory and written to the app's private storage after every change. */
class Store private constructor(private val file: File) {
    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppState> = _state
    val value: AppState get() = _state.value

    @Synchronized
    fun update(change: (AppState) -> AppState) {
        val next = change(_state.value)
        if (next == _state.value) return
        _state.value = next
        save(next)
    }

    /** Replace everything, used when a parent restores an emailed backup. */
    @Synchronized
    fun replace(state: AppState) { _state.value = state; save(state) }

    fun export(): String = Json.encode(value)

    private fun load(): AppState = try {
        if (file.exists()) Json.decode(file.readText()) else AppState(installDate = LocalDate.now().toString())
    } catch (e: Exception) {
        // Keep the unreadable file aside rather than lose it.
        file.copyTo(File(file.parentFile, "state.broken.${System.currentTimeMillis()}.json"), overwrite = true)
        AppState(installDate = LocalDate.now().toString())
    }

    private fun save(s: AppState) {
        val tmp = File(file.parentFile, "state.json.tmp")
        tmp.writeText(Json.encode(s))
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    companion object {
        @Volatile private var instance: Store? = null
        fun get(context: Context): Store = instance ?: synchronized(this) {
            instance ?: Store(File(context.applicationContext.filesDir, "state.json")).also { instance = it }
        }
        /** For tests: use a store backed by any file, and make it the shared instance. */
        fun forFile(file: File) = Store(file).also { instance = it }
    }
}
