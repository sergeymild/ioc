package com.example.data

import com.example.api.ReportSource
import com.example.api.journal
import com.ioc.Singleton

@Singleton
class HeavyDatabase : ReportSource {
    init {
        Thread.sleep(2000)
        journal("HeavyDatabase created")
    }

    override fun userName(): String {
        return "user"
    }
}
