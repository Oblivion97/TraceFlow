package com.traceflow.feature.gallery

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.traceflow.core.data.ProjectInfo
import com.traceflow.core.data.ProjectStore
import com.traceflow.core.domain.MemoryBudget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class GalleryViewModel(app: Application) : AndroidViewModel(app) {
    private val store = ProjectStore(app)

    /** What this device can hold; the new-canvas dialog uses it to warn about sizes that won't fit. */
    val budget = MemoryBudget.forThisProcess()

    private val _projects = MutableStateFlow<List<ProjectInfo>>(emptyList())
    val projects: StateFlow<List<ProjectInfo>> = _projects.asStateFlow()

    private val thumbCache = HashMap<String, Pair<Long, Bitmap?>>()

    fun refresh() {
        viewModelScope.launch {
            // Recovery first, so a project interrupted mid-save shows up restored rather than missing.
            store.recover()
            _projects.value = withContext(Dispatchers.IO) { store.list() }
        }
    }

    suspend fun thumbnail(info: ProjectInfo): Bitmap? {
        val key = info.file.absolutePath
        thumbCache[key]?.let { (modified, bmp) -> if (modified == info.modified) return bmp }
        val bmp = store.thumbnail(info.file)
        thumbCache[key] = info.modified to bmp
        return bmp
    }

    fun delete(file: File) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.delete(file) }
            thumbCache.remove(file.absolutePath)
            refresh()
        }
    }

    fun rename(
        file: File,
        name: String,
    ) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.rename(file, name) }
            refresh()
        }
    }
}
