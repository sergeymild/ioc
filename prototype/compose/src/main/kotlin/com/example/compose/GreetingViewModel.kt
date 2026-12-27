package com.example.compose

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.example.api.UserRepo

class GreetingViewModel(
    private val word: String,
    state: SavedStateHandle,
    repo: UserRepo
) : ViewModel() {
    val text = "$word, ${repo.userName()}"

    init {
        state["word"] = word
    }
}
