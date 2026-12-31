package com.example.posts

import com.ioc.Route
import kotlinx.serialization.Serializable

enum class PostTab { TEXT, COMMENTS }

@Serializable
data object PostList : Route

@Serializable
data class PostDetails(
    val postId: String,
    val tab: PostTab = PostTab.TEXT
) : Route
