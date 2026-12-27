package com.example.compose

import com.example.api.journal

interface Report {
    fun title(): String
}

class BuildReport : Report {
    init {
        journal("BuildReport created")
    }

    override fun title(): String {
        return "built on demand"
    }
}
