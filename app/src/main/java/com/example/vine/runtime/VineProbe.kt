package com.example.vine.runtime

import android.content.Context
import com.example.vine.VineClone
import com.example.vine.VineStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Runs the load stages (and optionally the clone's Application) and reports every step. */
object VineProbe {
    suspend fun run(
        ctx: Context,
        store: VineStore,
        clone: VineClone,
        deep: Boolean,
        fresh: Boolean = true,
        onUpdate: (List<ProbeStep>) -> Unit,
    ): ProbeReport {
        val steps = ArrayList<ProbeStep>()
        fun log(s: ProbeStep) = synchronized(steps) {
            steps.add(s)
            onUpdate(steps.toList())
        }
        try {
            val app = withContext(Dispatchers.IO) { VineRuntime.load(ctx, store, clone, fresh = fresh, log = ::log) }
            if (deep) {
                try {
                    withContext(Dispatchers.Main) { app.createApplication() }
                    log(ProbeStep(ProbeId.APP, true, "onCreate ok"))
                } catch (t: Throwable) {
                    log(ProbeStep(ProbeId.APP, false, t.brief()))
                }
            }
        } catch (_: Throwable) {
            // already reported by the failing stage
        }
        return ProbeReport(synchronized(steps) { steps.toList() })
    }
}
