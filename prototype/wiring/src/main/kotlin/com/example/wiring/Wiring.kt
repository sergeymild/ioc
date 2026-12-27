package com.example.wiring

import com.example.data.Database

object Wiring {
    fun userName(): String {
        return Database().userName()
    }
}
