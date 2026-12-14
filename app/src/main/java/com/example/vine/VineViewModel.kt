package com.example.vine

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class VineViewModel(app: Application) : AndroidViewModel(app) {
    val store = VineStore(app)

    private val _clones = MutableStateFlow<List<VineClone>>(emptyList())
    val clones: StateFlow<List<VineClone>> = _clones.asStateFlow()

    private val _apps = MutableStateFlow<List<InstalledApp>>(emptyList())
    val apps: StateFlow<List<InstalledApp>> = _apps.asStateFlow()

    /** pkg being cloned right now + progress 0..1 */
    private val _busy = MutableStateFlow<Pair<String, Float>?>(null)
    val busy: StateFlow<Pair<String, Float>?> = _busy.asStateFlow()

    private val _error = MutableStateFlow<VineError?>(null)
    val error: StateFlow<VineError?> = _error.asStateFlow()

    init {
        viewModelScope.launch {
            _clones.value = withContext(Dispatchers.IO) { store.load() }
        }
    }

    fun loadApps() {
        viewModelScope.launch { _apps.value = VineScanner.launchableApps(getApplication()) }
    }

    fun clone(app: InstalledApp, onDone: () -> Unit) {
        if (_busy.value != null) return
        _busy.value = app.pkg to 0f
        viewModelScope.launch {
            try {
                val created = VineInstaller.clone(getApplication(), store, app.pkg, _clones.value) {
                    _busy.value = app.pkg to it
                }
                val next = _clones.value + created
                withContext(Dispatchers.IO) { store.save(next) }
                _clones.value = next
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (e: VineException) {
                _error.value = e.error
            } catch (e: Exception) {
                _error.value = VineError.FAILED
            } finally {
                _busy.value = null
            }
        }
    }

    fun rename(id: String, label: String) {
        val clean = label.trim()
        if (clean.isEmpty()) return
        val next = _clones.value.map { if (it.id == id) it.copy(label = clean) else it }
        _clones.value = next
        viewModelScope.launch(Dispatchers.IO) { store.save(next) }
    }

    fun delete(id: String) {
        val next = _clones.value.filterNot { it.id == id }
        _clones.value = next
        viewModelScope.launch(Dispatchers.IO) {
            store.delete(id)
            store.save(next)
        }
    }

    fun clearError() {
        _error.value = null
    }
}
