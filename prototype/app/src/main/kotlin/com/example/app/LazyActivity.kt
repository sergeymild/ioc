package com.example.app

import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.api.ReportSource
import com.example.compose.Action
import com.example.compose.Fact
import com.ioc.Inject
import kotlin.concurrent.thread

class LazyActivity : ComponentActivity() {
    @Inject
    lateinit var db: Lazy<ReportSource>

    private var result by mutableStateOf("not called on this screen")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showExample("lazy") {
            Fact("Database", result, "example.lazy.result")
            Action("Call the database", "example.lazy.call", ::call)
        }
    }

    private fun call() {
        result = "calling..."
        thread {
            val start = SystemClock.elapsedRealtime()
            val name = db.value.userName()
            val took = SystemClock.elapsedRealtime() - start
            runOnUiThread {
                result = "answered \"$name\" in $took ms"
            }
        }
    }
}
