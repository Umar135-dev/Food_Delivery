package com.example.menu_app
import android.app.Application
import com.example.menu_app.data.Backend

class MenuApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        Backend.ensureConfigured()
    }
}