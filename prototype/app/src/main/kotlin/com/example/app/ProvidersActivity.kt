package com.example.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.api.label
import com.example.compose.Action
import com.example.compose.Fact
import com.ioc.Inject

class ProvidedValues {
    @Inject
    @EveryTime
    lateinit var every: String

    @Inject
    @Once
    lateinit var once: String

    @Inject
    lateinit var clock: PhoneClock
}

class ProvidersActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showExample("providers") {
            var values by remember { mutableStateOf(ProvidedValues()) }
            Fact("Function", values.every, "example.providers.every")
            Fact("@Singleton function", values.once, "example.providers.once")
            Fact("Property", label("PhoneClock", values.clock), "example.providers.clock")
            Action("Request again", "example.providers.again") { values = ProvidedValues() }
        }
    }
}
