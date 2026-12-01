package com.knmusic.appress

import android.app.Application

class AppressApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AppContainer.init(this)
    }
}
