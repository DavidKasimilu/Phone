package com.example.telecom

import android.app.ActivityManager
import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.example.MainActivity

/**
 * A message / missed call card drawn over whatever is on screen, including a Vine clone, which runs
 * in its own process where the in-app banner cannot reach. Needs "Display over other apps".
 */
object XenoPopupOverlay {
    private val main = Handler(Looper.getMainLooper())
    private var shown: View? = null
    private var shownBy: WindowManager? = null
    private var lastKey = ""
    private var lastAt = 0L
    private var timeout: Runnable? = null

    /** True while one of the clone processes (":v0", ":v1"…) owns the screen. */
    fun isCloneInFront(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        val prefix = context.packageName + ":v"
        return am.runningAppProcesses.orEmpty().any {
            it.processName.startsWith(prefix) &&
                it.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
        }
    }

    fun isPhoneOrCloneInFront(context: Context): Boolean =
        !OngoingCallHelper.isScreenOffOrLocked(context) &&
            (MainActivity.isAppInForeground || isCloneInFront(context))

    /**
     * Returns false when it cannot draw, so the caller keeps the normal system heads-up.
     * [key] stops the same event, reported twice, from popping up twice.
     */
    fun show(
        context: Context,
        key: String,
        title: String,
        text: String,
        avatar: Bitmap,
        open: PendingIntent,
        actions: List<Pair<String, PendingIntent>>,
    ): Boolean {
        val app = context.applicationContext
        // Inside the Phone app the card belongs to its own window and needs no permission
        if (!MainActivity.isAppInForeground && !XenoOverlayService.canDrawOverlays(app)) return false
        synchronized(this) {
            val now = System.currentTimeMillis()
            if (key == lastKey && now - lastAt < 10_000L) return true
            lastKey = key
            lastAt = now
        }
        main.post {
            try {
                draw(app, title, text, avatar, open, actions)
            } catch (e: Exception) {
                Log.e("XenoPopupOverlay", "Could not show popup", e)
            }
        }
        return true
    }

    private fun dismiss(app: Context) {
        val view = shown ?: return
        shown = null
        timeout?.let { main.removeCallbacks(it) }
        runCatching { (shownBy ?: return).removeViewImmediate(view) }
        shownBy = null
    }

    private fun draw(
        app: Context,
        title: String,
        text: String,
        avatar: Bitmap,
        open: PendingIntent,
        actions: List<Pair<String, PendingIntent>>,
    ) {
        dismiss(app)
        val d = app.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        fun label(value: String, size: Float, colour: Int, lines: Int) = TextView(app).apply {
            this.text = value
            textSize = size
            setTextColor(colour)
            maxLines = lines
            ellipsize = TextUtils.TruncateAt.END
        }
        fun send(intent: PendingIntent) {
            dismiss(app)
            runCatching { intent.send() }
        }

        val head = LinearLayout(app).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(ImageView(app).apply { setImageBitmap(avatar) }, LinearLayout.LayoutParams(dp(44), dp(44)))
            addView(
                LinearLayout(app).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), 0, 0, 0)
                    addView(label(title, 16f, Color.WHITE, 1))
                    addView(label(text, 14f, 0xFFBDBDBD.toInt(), 2))
                },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
            )
        }
        val buttons = LinearLayout(app).apply {
            gravity = Gravity.END
            (actions.map { it.first to { send(it.second) } } + ("Dismiss" to { dismiss(app) })).forEach { (name, run) ->
                addView(
                    label(name, 14f, 0xFF8AB4F8.toInt(), 1).apply {
                        setPadding(dp(14), dp(12), dp(14), dp(4))
                        setOnClickListener { run() }
                    },
                )
            }
        }
        val card = LinearLayout(app).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(10), dp(8))
            background = GradientDrawable().apply {
                setColor(0xFF222222.toInt())
                cornerRadius = 28 * d
            }
            addView(head)
            addView(buttons)
            setOnClickListener { send(open) }
        }
        val holder = LinearLayout(app).apply {
            setPadding(dp(12), 0, dp(12), 0)
            addView(card, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        @Suppress("DEPRECATION")
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP
            y = dp(12)
        }
        // "Block overlays" hides overlay windows over our own screens, the card included, so inside
        // the Phone app it is attached to the activity as a panel instead
        val activity = MainActivity.inFront?.get()?.takeIf { MainActivity.isAppInForeground && !it.isFinishing }
        val manager = activity?.windowManager ?: app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        if (activity != null) {
            params.type = WindowManager.LayoutParams.TYPE_APPLICATION_PANEL
            params.token = activity.window.decorView.windowToken
            // A panel starts at the very top of the screen: stay clear of the status bar
            params.y = dp(48)
        }
        manager.addView(holder, params)
        shown = holder
        shownBy = manager
        timeout = Runnable { dismiss(app) }.also { main.postDelayed(it, 8_000L) }
    }
}
