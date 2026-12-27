package com.example.routes

interface Directory {
    fun ids(): List<String>

    fun name(userId: String): String
}

class SampleDirectory : Directory {
    private val names = mapOf(
        "1" to "Alice",
        "2" to "Bob"
    )

    override fun ids(): List<String> {
        return names.keys.toList()
    }

    override fun name(userId: String): String {
        return names.getValue(userId)
    }
}
