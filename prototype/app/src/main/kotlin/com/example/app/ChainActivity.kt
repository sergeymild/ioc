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
import com.example.feature.CoffeeScreen

class ChainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showExample("chain") {
            var screen by remember { mutableStateOf(CoffeeScreen()) }
            val coffee = screen.coffee
            val machine = coffee.machine
            Fact("Requested", label("Coffee", coffee), "example.chain.coffee")
            Fact("Coffee needs a machine", label("Machine", machine), "example.chain.machine")
            Fact("Machine needs a pump", label("Pump", machine.pump), "example.chain.pump")
            Fact("Machine needs a heater", label("Heater", machine.heater), "example.chain.heater")
            Action("Request again", "example.chain.again") { screen = CoffeeScreen() }
        }
    }
}
