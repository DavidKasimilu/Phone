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
import kotlinx.coroutines.delay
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
                withContext(Dispatchers.IO) {
                    store.save(next)
                    // WhatsApp crashes on its first screen without Extra compatibility
                    if (created.pkg == "com.whatsapp" || created.pkg == "com.whatsapp.w4b") {
                        VineSettings.save(store, created.id, VineSettings.load(store, created.id).copy(engine2 = true))
                    }
                }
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
     * Opens a clone inside the Phone app. It runs in its own process, so a crash in the clone
     * cannot take the Phone app down. Reports and crash traces are written by that process.
     */
    fun open(clone: VineClone, start: (Intent?) -> Unit) {
        val app = getApplication<android.app.Application>()
        val alreadyRunning = com.example.vine.runtime.VineSlots.runsClone(app, clone.id)
        val slot = com.example.vine.runtime.VineSlots.pick(app, clone.id)
        if (slot == null) {
            _error.value = VineError.BUSY
            return
        }
        val ownTask = VineSettings.load(store, clone.id).ownTask
        if (alreadyRunning && ownTask && com.example.vine.runtime.VineSlots.bringToFront(app, slot)) {
            start(null)
            return
        }
        // Keep the logs of a launch that is still running; only a fresh start begins a fresh log
        if (!alreadyRunning) {
            com.example.vine.runtime.VineReports.keepPrevious(store, clone.id)
            com.example.vine.runtime.VineReports.clear(store, clone.id)
        }
        _probe.value = null
        start(VineLaunch.processIntent(app.packageName, slot, clone.id, ownTask))
    }

    /** Launch report and last crash trace of a clone, as text. */
    fun logs(id: String): String =
        com.example.vine.runtime.VineReports.read(store, id) + "\n" +
            com.example.vine.runtime.VineReports.readGlobal(store) + "\n" +
            VineExit.recent(getApplication())

    /** Gathers every log source off the main thread, then hands the text over. */
    fun collectLogs(id: String, done: (String) -> Unit) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) { logs(id) + "\n" + VineLogcat.recent() }
            done(text)
        }
    }

    /** Saves every clone's logs to Downloads/logs; [done] gets the file's path, or null if it failed. */
    fun downloadLogs(done: (String?) -> Unit) {
        viewModelScope.launch {
            val path = withContext(Dispatchers.IO) {
                runCatching { VineLogExport.save(getApplication(), store) }.getOrNull()
            }
            done(path)
        }
    }

    private val _running = MutableStateFlow<Set<String>>(emptySet())
    val running: StateFlow<Set<String>> = _running.asStateFlow()

    fun refreshRunning() {
        viewModelScope.launch {
            _running.value = withContext(Dispatchers.IO) {
                com.example.vine.runtime.VineSlots.runningCloneIds(getApplication())
            }
        }
    }

    fun stop(clone: VineClone) {
        com.example.vine.runtime.VineSlots.stop(getApplication(), clone.id)
        viewModelScope.launch {
            delay(600)
            refreshRunning()
        }
    }

    fun clearData(clone: VineClone) {
        viewModelScope.launch {
            com.example.vine.runtime.VineSlots.stop(getApplication(), clone.id)
            delay(500)
            withContext(Dispatchers.IO) {
                store.clearData(clone.id)
                com.example.vine.runtime.VineReports.clear(store, clone.id)
            }
            refreshRunning()
        }
    }

    /** Re-copies the app's files from the installed original, keeping the clone's data. */
    fun refresh(clone: VineClone) {
        if (_busy.value != null) return
        _busy.value = clone.pkg to 0f
        viewModelScope.launch {
            try {
                com.example.vine.runtime.VineSlots.stop(getApplication(), clone.id)
                delay(500)
                val updated = VineInstaller.refresh(getApplication(), store, clone) { _busy.value = clone.pkg to it }
                val next = _clones.value.map { if (it.id == clone.id) updated else it }
                withContext(Dispatchers.IO) { store.save(next) }
                _clones.value = next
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

    private val prefs = getApplication<android.app.Application>()
        .getSharedPreferences("vine_prefs", android.content.Context.MODE_PRIVATE)
    private val _lock = MutableStateFlow(prefs.getBoolean("lock", false))
    val lockEnabled: StateFlow<Boolean> = _lock.asStateFlow()

    fun setLock(on: Boolean) {
        _lock.value = on
        prefs.edit().putBoolean("lock", on).apply()
    }

    fun settings(id: String): CloneSettings = VineSettings.load(store, id)

    fun saveSettings(id: String, s: CloneSettings) = VineSettings.save(store, id, s)

    fun clearError() {
        _error.value = null
    }
}
