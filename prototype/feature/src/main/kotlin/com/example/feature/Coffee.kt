package com.example.feature

import com.ioc.Inject

class Pump

class Heater

class Machine(val pump: Pump, val heater: Heater)

class Coffee(val machine: Machine)

class CoffeeScreen {
    @Inject
    lateinit var coffee: Coffee
}
