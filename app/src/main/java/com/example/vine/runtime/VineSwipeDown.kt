package com.example.vine.runtime

import android.app.Activity
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyboardShortcutGroup
import android.view.Menu
import android.view.MotionEvent
import android.view.Window

/**
 * Pull down from the top quarter of a cloned app's screen to open the Phone app's notification
 * drawer, with the same movement as on the Phone app's own screens. The clone is only paused
 * behind the drawer. Every event is still handed to the clone as before.
 */
internal object VineSwipeDown {
    private const val DRAWER = "com.example.VineDrawerActivity"

    fun attach(activity: Activity) {
        // After onCreate, so this sits outside whatever wrapper the app puts on its own window
        Handler(Looper.getMainLooper()).post {
            try {
                val window = activity.window ?: return@post
                val inner = window.callback ?: return@post
                if (inner !is Callback) window.callback = Callback(activity, inner)
            } catch (t: Throwable) {
                Log.w("Vine", "swipe down not attached", t)
            }
        }
    }

    private class Callback(
        private val activity: Activity,
        private val inner: Window.Callback,
    ) : Window.Callback by inner {
        private var downX = 0f
        private var downY = 0f
        private var armed = false

        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    armed = downY <= activity.resources.displayMetrics.heightPixels * 0.25f
                }
                MotionEvent.ACTION_POINTER_DOWN -> armed = false
                MotionEvent.ACTION_MOVE -> if (armed) {
                    val density = activity.resources.displayMetrics.density
                    val dx = kotlin.math.abs(event.rawX - downX)
                    val dy = event.rawY - downY
                    if (dy < -12f * density || (dx > 16f * density && dx > kotlin.math.abs(dy))) {
                        armed = false
                    } else if (dy >= 36f * density && dy > dx * 1.35f) {
                        armed = false
                        if (openDrawer()) {
                            // The clone sees the gesture end here, so nothing stays pressed or scrolling
                            val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                            inner.dispatchTouchEvent(cancel)
                            cancel.recycle()
                            return true
                        }
                    }
                }
            }
            return inner.dispatchTouchEvent(event)
        }

        private fun openDrawer(): Boolean = try {
            activity.startActivity(Intent().setClassName(VineLaunch.hostPkg, DRAWER))
            true
        } catch (t: Throwable) {
            Log.w("Vine", "drawer not opened", t)
            false
        }

        // Kotlin's delegation skips Java default methods, so these two are passed on by hand
        override fun onPointerCaptureChanged(hasCapture: Boolean) = inner.onPointerCaptureChanged(hasCapture)

        override fun onProvideKeyboardShortcuts(
            data: MutableList<KeyboardShortcutGroup>?,
            menu: Menu?,
            deviceId: Int,
        ) = inner.onProvideKeyboardShortcuts(data, menu, deviceId)
    }
}
