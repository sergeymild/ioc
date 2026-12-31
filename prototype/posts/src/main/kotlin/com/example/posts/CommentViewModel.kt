package com.example.posts

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel

data class CommentDraft(val postId: String) {
    var text by mutableStateOf("")
}

class CommentViewModel(
    val draft: CommentDraft,
    private val repository: PostRepository
) : ViewModel() {
    fun send() {
        repository.comment(draft.postId, draft.text)
        draft.text = ""
    }
}
