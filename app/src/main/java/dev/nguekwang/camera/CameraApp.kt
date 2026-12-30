package dev.nguekwang.camera

import android.app.Application

class CameraApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Snaps.clear(this)
        Screenshots.schedule(this)
        SelfUpdate.start(this)
    }
}
