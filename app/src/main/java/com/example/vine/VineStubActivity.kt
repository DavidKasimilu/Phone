package com.example.vine

import android.app.Activity
import android.os.Bundle

/**
 * Placeholder screen declared in the manifest. Android is asked to open this; Vine swaps in the
 * clone's real activity at that moment. If it ever really runs (for example after the Phone app
 * was killed and restored) there is nothing to show, so it closes itself.
 */
class VineStubActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        finish()
    }
}
