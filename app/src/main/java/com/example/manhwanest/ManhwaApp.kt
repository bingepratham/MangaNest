package com.example.manhwanest

import android.app.Application
import com.example.manhwanest.ui.theme.AppFonts
import com.example.manhwanest.update.AppUpdater

class ManhwaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppFonts.init(this)
        AppUpdater.watch(this)
    }
}
