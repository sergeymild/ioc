package com.example.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.ui.unit.dp
import com.example.posts.PostList
import com.ioc.AppNavigation

class PostsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showExample("posts") {
            NestedScreen(height = 720.dp) {
                AppNavigation(start = PostList)
            }
        }
    }
}
