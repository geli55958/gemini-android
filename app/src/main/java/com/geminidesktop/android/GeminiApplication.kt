package com.geminidesktop.android

import android.app.Application
import com.geminidesktop.android.di.AppContainer

/**
 * Application entry point holding the singleton [AppContainer].
 */
class GeminiApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(applicationContext)
    }
}
