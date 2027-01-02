package com.geminidesktop.android

import android.app.Application
import com.geminidesktop.android.di.AndroidAppContainer

/**
 * Application entry point holding the singleton [AndroidAppContainer].
 */
class GeminiApplication : Application() {

    lateinit var container: AndroidAppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AndroidAppContainer(applicationContext)
    }
}
