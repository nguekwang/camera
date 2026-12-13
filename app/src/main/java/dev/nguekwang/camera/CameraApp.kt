package dev.nguekwang.camera

import android.app.Application

class CameraApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // A new process means the app was closed: snaps from last time are gone.
        Snaps.clear(this)
        Screenshots.schedule(this)
    }
}
