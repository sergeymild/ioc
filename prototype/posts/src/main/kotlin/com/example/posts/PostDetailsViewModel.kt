package com.example.posts

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel

private const val LIKES = "likes"

class PostDetailsViewModel(
    val postId: String,
    val tab: PostTab = PostTab.TEXT,
    private val state: SavedStateHandle,
    repository: PostRepository
) : ViewModel() {
    val post = repository.post(postId)
    val next = repository.all().first { it.id != postId }
    val likes = state.getStateFlow(LIKES, 0)

    fun like() {
        state[LIKES] = likes.value + 1
    }
}
