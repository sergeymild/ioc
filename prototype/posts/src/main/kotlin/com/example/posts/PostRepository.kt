package com.example.posts

import androidx.compose.runtime.mutableStateListOf
import com.ioc.Singleton

class Post(
    val id: String,
    val title: String,
    val text: String,
    val comments: MutableList<String>
)

@Singleton
class PostRepository {
    private val posts = listOf(
        Post("1", "Coroutines", "A coroutine can wait without a blocked thread.", mutableStateListOf("Nice", "Thanks")),
        Post("2", "Compose", "A composable describes the screen for a state.", mutableStateListOf("More, please"))
    )

    fun all(): List<Post> {
        return posts
    }

    fun post(id: String): Post {
        return posts.first { it.id == id }
    }

    fun comment(postId: String, text: String) {
        post(postId).comments.add(text)
    }
}
