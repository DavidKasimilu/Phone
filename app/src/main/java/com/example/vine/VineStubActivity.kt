package com.example.vine

import android.app.Activity
import android.graphics.Typeface
import android.os.Bundle
import android.widget.ScrollView
import android.widget.TextView
import com.example.vine.runtime.VineReports

/**
 * Placeholder screen Android is asked to open; Vine swaps the clone's real screen in at that
 * moment. It only ever shows up when that failed, and then it shows the launch report.
 */
open class VineStubActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getStringExtra("vine.report") ?: intent.getStringExtra("vine.clone")
        val report = id?.let { VineReports.read(VineStore(this), it) }
        if (report.isNullOrBlank()) {
            finish()
            return
        }
        val view = TextView(this).apply {
            text = report
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            setPadding(32, 160, 32, 48)
        }
        setContentView(ScrollView(this).apply { addView(view) })
    }
}

class VineStub0 : VineStubActivity()
class VineStub1 : VineStubActivity()
class VineStub2 : VineStubActivity()
class VineStub3 : VineStubActivity()
class VineStub4 : VineStubActivity()
