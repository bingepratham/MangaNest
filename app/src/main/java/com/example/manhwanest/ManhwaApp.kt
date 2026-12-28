package com.example.manhwanest

import android.app.Application
import com.example.manhwanest.ui.theme.AppFonts

class ManhwaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppFonts.init(this)
    }
}
