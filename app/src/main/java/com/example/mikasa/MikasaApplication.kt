package com.example.mikasa

import android.app.Application
import android.util.Log
import com.example.mikasa.data.SettingsRepository

class MikasaApplication : Application() {
    lateinit var repository: SettingsRepository
        private set

    override fun onCreate() {
        super.onCreate()
        repository = SettingsRepository(this)
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                Log.e(TAG, "Uncaught exception on thread ${thread.name}", throwable)
                repository.recordCrashSync(throwable.message ?: throwable::class.java.simpleName)
            } catch (_: Throwable) {
                // Never throw from the uncaught exception handler
            }
            previousHandler?.uncaughtException(thread, throwable)
        }
    }

    companion object {
        private const val TAG = "MikasaApp"
    }
}
