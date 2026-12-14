package com.example.vine

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import android.content.Intent
import com.example.vine.runtime.ProbeId
import com.example.vine.runtime.ProbeReport
import com.example.vine.runtime.ProbeStep
import com.example.vine.runtime.VineHook
import com.example.vine.runtime.VineLaunch
import com.example.vine.runtime.VineRuntime
import com.example.vine.runtime.VineProbe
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

    data class ProbeUi(val cloneId: String, val running: Boolean, val report: ProbeReport)

    private val _probe = MutableStateFlow<ProbeUi?>(null)
    val probe: StateFlow<ProbeUi?> = _probe.asStateFlow()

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
        com.example.vine.runtime.VineRuntime.unload(id)
        val next = _clones.value.filterNot { it.id == id }
        _clones.value = next
        viewModelScope.launch(Dispatchers.IO) {
            store.delete(id)
            store.save(next)
        }
    }

    /** Phase 2 test: load the clone's code and resources; [deep] also starts its Application. */
    fun probe(clone: VineClone, deep: Boolean) {
        if (_probe.value?.running == true) return
        _probe.value = ProbeUi(clone.id, true, ProbeReport(emptyList()))
        viewModelScope.launch {
            val report = VineProbe.run(getApplication(), store, clone, deep) {
                _probe.value = ProbeUi(clone.id, true, ProbeReport(it))
            }
            _probe.value = ProbeUi(clone.id, false, report)
        }
    }

    /**
     * Opens a clone inside the Phone app: loads it, starts its Application, then hands [start]
     * the intent that opens its launcher screen. Failures stay visible as red stage icons.
     */
    fun open(clone: VineClone, start: (Intent) -> Unit) {
        if (_probe.value?.running == true) return
        _probe.value = ProbeUi(clone.id, true, ProbeReport(emptyList()))
        viewModelScope.launch {
            val report = VineProbe.run(getApplication(), store, clone, deep = true, fresh = false) {
                _probe.value = ProbeUi(clone.id, true, ProbeReport(it))
            }
            val app = VineRuntime.get(clone.id)
            var shown = report
            if (report.ok && app != null) {
                try {
                    VineHook.install(getApplication())
                    val intent = VineLaunch.launcherIntent(app)
                    if (intent != null) {
                        _probe.value = ProbeUi(clone.id, false, report)
                        start(intent)
                        return@launch
                    }
                    shown = ProbeReport(report.steps + ProbeStep(ProbeId.APP, false, "no launcher screen"))
                } catch (t: Throwable) {
                    shown = ProbeReport(report.steps + ProbeStep(ProbeId.APP, false, t.toString()))
                }
            }
            _probe.value = ProbeUi(clone.id, false, shown)
        }
    }

    fun clearError() {
        _error.value = null
    }
}
