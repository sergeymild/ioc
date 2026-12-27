package com.example.profile

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.example.api.UserRepo
import com.example.api.journal

class DetailsViewModel(repo: UserRepo, state: SavedStateHandle) : ViewModel() {
    val argument: String? = state["argument"]
    val name = repo.userName()

    override fun onCleared() {
        journal("DetailsViewModel cleared $argument")
    }
}
