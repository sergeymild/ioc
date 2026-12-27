package com.example.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import com.example.api.compare
import com.example.api.label
import com.example.compose.Action
import com.example.compose.Fact
import com.ioc.Inject

class ApplicationActivity : ComponentActivity() {
    @Inject
    lateinit var info: AppInfo

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as CatalogApp
        showExample("application") {
            Fact(
                "Context of AppInfo and the application",
                compare("Application", info.context, app),
                "example.application.context"
            )
            Fact("App name, read with this context", info.title(), "example.application.title")
            Fact("This screen", label("Activity", this), "example.application.activity")
            Fact("The clock of the Application class, app started at", app.startedAt, "example.application.started")
            Action("Recreate the screen", "example.application.recreate", ::recreate)
        }
    }
}
