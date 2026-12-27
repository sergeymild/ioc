package com.example.profile

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.example.api.Offline
import com.example.api.UserRepo
import com.example.api.journal

class ProfileViewModel(
    repo: UserRepo,
    @Offline offline: UserRepo,
    private val state: SavedStateHandle
) : ViewModel() {
    val name = repo.userName()
    val offlineName = offline.userName()
    val title: String? = state["title"]
    val taps = state.getStateFlow("taps", 0)

    fun tap() {
        state["taps"] = taps.value + 1
    }

    override fun onCleared() {
        journal("ProfileViewModel cleared")
    }
}
