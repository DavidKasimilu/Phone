package com.example.vine

import android.app.Application
import com.example.vine.runtime.VineHost

/** Needed so clone processes (:v0 ...) get set up before anything else in them runs. */
class VineApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        VineHost.onAppCreate(this)
        com.example.telecom.OngoingCallNotifier.start(this)
    }
}
