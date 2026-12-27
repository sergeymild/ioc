package com.example.feature

import com.example.api.UserRepo

class Greeting(private val repo: UserRepo, private val word: String = "Hello") {
    fun text(): String {
        return "$word, ${repo.userName()}"
    }
}
