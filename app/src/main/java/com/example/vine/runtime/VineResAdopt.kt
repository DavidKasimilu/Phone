package com.example.vine.runtime

import android.content.Context
import android.content.res.AssetManager
import android.content.res.Resources
import android.util.Log
import java.lang.reflect.Modifier

/**
 * Some apps build their own Resources objects while their Activity is being attached, before Vine
 * can swap in the clone's resources, so those objects still read the Phone app's files. This finds
 * such objects and points them at the clone's resources. System resources are never touched.
 */
object VineResAdopt {
    private val getImpl by lazy { Resources::class.java.getDeclaredMethod("getImpl").apply { isAccessible = true } }
    private val setImpl by lazy {
        Resources::class.java.getDeclaredMethod("setImpl", Class.forName("android.content.res.ResourcesImpl"))
            .apply { isAccessible = true }
    }
    private val apkAssets by lazy { AssetManager::class.java.getDeclaredMethod("getApkAssets").apply { isAccessible = true } }

    fun paths(r: Resources): List<String> = try {
        (apkAssets.invoke(r.assets) as Array<*>).mapNotNull { a ->
            a?.javaClass?.getDeclaredMethod("getDebugName")?.apply { isAccessible = true }?.invoke(a)?.toString()
        }
    } catch (t: Throwable) {
        emptyList()
    }

    fun adopt(r: Resources?, guest: Resources, hostApk: String): Boolean {
        if (r == null || r === guest || r === Resources.getSystem()) return false
        if (paths(r).none { it == hostApk }) return false
        return try {
            setImpl.invoke(r, getImpl.invoke(guest))
            true
        } catch (t: Throwable) {
            Log.w("Vine", "resources not adopted", t)
            false
        }
    }

    /** Re-points any Resources that cannot see the clone's own apk. */
    fun adoptForeign(r: Resources?, guest: Resources, guestApk: String): Boolean {
        if (r == null || r === guest || r === Resources.getSystem()) return false
        val from = paths(r)
        if (from.isEmpty() || guestApk in from) return false
        return try {
            setImpl.invoke(r, getImpl.invoke(guest))
            true
        } catch (t: Throwable) {
            Log.e("Vine", "resources not adopted", t)
            false
        }
    }

    /** Every Resources object alive in this process; Android keeps a weak list of them. */
    fun live(): List<Resources> = try {
        val set = Resources::class.java.getDeclaredField("sResourcesHistory")
            .apply { isAccessible = true }.get(null) as Set<*>
        synchronized(set) { set.filterIsInstance<Resources>() }
    } catch (t: Throwable) {
        Log.w("Vine", "resource list unavailable", t)
        emptyList()
    }

    /**
     * Apps such as WhatsApp wrap Resources in a class of their own, built while the screen is being
     * attached and held where a field scan cannot find it. Only the clone's own classes are touched.
     */
    fun adoptWrappers(clone: ClassLoader, guest: Resources, hostApk: String): Int {
        val framework = Resources::class.java.classLoader
        val phone = VineResAdopt::class.java.classLoader
        return live().count { r ->
            val owner = r.javaClass.classLoader
            owner !== framework && owner !== phone && r.javaClass != Resources::class.java && adopt(r, guest, hostApk)
        }
    }

    /** Looks through the fields of [target] (and its clone-side superclasses) for Resources or Context holders. */
    fun scan(target: Any, stopAt: Class<*>, guest: Resources, hostApk: String): Int {
        var fixed = 0
        var c: Class<*>? = target.javaClass
        while (c != null && c != stopAt) {
            for (f in c.declaredFields) {
                if (Modifier.isStatic(f.modifiers)) continue
                try {
                    if (Resources::class.java.isAssignableFrom(f.type)) {
                        f.isAccessible = true
                        if (adopt(f.get(target) as? Resources, guest, hostApk)) fixed++
                    } else if (Context::class.java.isAssignableFrom(f.type)) {
                        f.isAccessible = true
                        val v = f.get(target) as? Context
                        if (v != null && v !== target && adopt(v.resources, guest, hostApk)) fixed++
                    }
                } catch (_: Throwable) {
                }
            }
            c = c.superclass
        }
        return fixed
    }
}
