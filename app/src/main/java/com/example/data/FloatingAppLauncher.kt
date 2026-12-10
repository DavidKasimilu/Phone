package com.example.data

import android.app.ActivityManager
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast

/**
 * Opens any installed app from the clone space in a floating window, with a thin bar on top that has
 * only an X.
 *
 * What Android allows (and what this does about it):
 *  - The window is requested as a floating, windowed rectangle. Phones and tablets that have
 *    freeform / pop-up windows (Samsung pop-up view, DeX, desktop mode, the "freeform windows"
 *    developer option) honour that; on other phones Android opens the app full screen.
 *  - The bar is drawn by this app as an overlay, so it stays above every other app, including ones
 *    opened afterwards. X returns to this app and stops the launched app.
 * Android does not let an app embed another app's screen inside its own window, or pin another
 * app's window above everything, without system-level permission.
 */
object FloatingAppLauncher {
    private var bar: View? = null
    private var launchedPackage: String? = null
    private val main = Handler(Looper.getMainLooper())

    private fun dp(context: Context, v: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, context.resources.displayMetrics).toInt()

    fun launch(context: Context, packageName: String, label: String): Boolean {
        val app = context.applicationContext
        val intent = app.packageManager.getLaunchIntentForPackage(packageName)
        if (intent == null) {
            Toast.makeText(app, "$label can't be opened", Toast.LENGTH_SHORT).show()
            return false
        }
        if (!Settings.canDrawOverlays(app)) {
            Toast.makeText(app, "Allow \"Show over other apps\" so $label can float", Toast.LENGTH_LONG).show()
            try {
                app.startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${app.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {
            }
            return false
        }

        dismissBar()

        val metrics = app.resources.displayMetrics
        val barHeight = dp(app, 34f)
        val width = (metrics.widthPixels * 0.94f).toInt()
        val height = (metrics.heightPixels * 0.66f).toInt()
        val left = (metrics.widthPixels - width) / 2
        val top = dp(app, 56f) + barHeight
        val bounds = Rect(left, top, left + width, top + height)

        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        return try {
            val options = ActivityOptions.makeBasic().setLaunchBounds(bounds)
            app.startActivity(intent, options.toBundle())
            launchedPackage = packageName
            showBar(app, label, left, top - barHeight, width, barHeight)
            true
        } catch (e: Exception) {
            Toast.makeText(app, "Couldn't open $label", Toast.LENGTH_SHORT).show()
            false
        }
    }

    private fun showBar(app: Context, label: String, x: Int, y: Int, width: Int, height: Int) {
        val wm = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager

        val root = FrameLayout(app).apply {
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E61C1C1E"))
                cornerRadii = floatArrayOf(
                    dp(app, 14f).toFloat(), dp(app, 14f).toFloat(),
                    dp(app, 14f).toFloat(), dp(app, 14f).toFloat(), 0f, 0f, 0f, 0f
                )
            }
        }
        val title = TextView(app).apply {
            text = label
            setTextColor(Color.parseColor("#D0D0D0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 1
            gravity = Gravity.CENTER_VERTICAL
        }
        root.addView(
            title,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.START or Gravity.CENTER_VERTICAL
            ).apply { marginStart = dp(app, 14f) }
        )
        val close = TextView(app).apply {
            text = "\u2715"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            gravity = Gravity.CENTER
            setOnClickListener { closeLaunchedApp(app) }
        }
        root.addView(
            close,
            FrameLayout.LayoutParams(dp(app, 44f), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.END)
        )

        val params = WindowManager.LayoutParams(
            width,
            height,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            this.x = x
            this.y = y
        }
        try {
            wm.addView(root, params)
            bar = root
        } catch (_: Exception) {
        }
    }

    @Suppress("DEPRECATION")
    private fun overlayWindowType(): Int =
        if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else WindowManager.LayoutParams.TYPE_PHONE

    /** The X: back to this app, and the launched app is stopped. */
    private fun closeLaunchedApp(app: Context) {
        val pkg = launchedPackage
        dismissBar()
        try {
            app.startActivity(
                Intent(app, com.example.MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
        } catch (_: Exception) {
        }
        if (pkg != null) {
            // Once this app is in front, the launched app counts as background and can be stopped
            main.postDelayed({
                try {
                    (app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).killBackgroundProcesses(pkg)
                } catch (_: Exception) {
                }
            }, 600)
        }
        launchedPackage = null
    }

    /** Removes the bar (also called when this app comes back to the front on its own). */
    fun dismissBar() {
        val view = bar ?: return
        bar = null
        try {
            (view.context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(view)
        } catch (_: Exception) {
        }
    }
}
