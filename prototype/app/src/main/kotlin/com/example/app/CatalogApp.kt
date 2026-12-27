package com.example.app

import android.app.Application
import android.util.Log
import androidx.compose.runtime.mutableStateListOf
import com.example.api.journal
import com.ioc.Inject

val events = mutableStateListOf<String>()

class CatalogApp : Application() {
    @Inject
    lateinit var clock: PhoneClock

    lateinit var startedAt: String

    override fun onCreate() {
        super.onCreate()
        startedAt = clock.time()
        journal = { event ->
            Log.i("DI", event)
            events.add("${clock.time()} $event")
        }
    }
}
