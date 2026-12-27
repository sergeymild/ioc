package com.example.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import com.example.compose.Fact
import com.example.feature.Greeting
import com.ioc.Inject

class DefaultsActivity : ComponentActivity() {
    @Inject
    lateinit var greeting: Greeting

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showExample("defaults") {
            Fact("The default word and the name from the graph", greeting.text(), "example.defaults.text")
        }
    }
}
