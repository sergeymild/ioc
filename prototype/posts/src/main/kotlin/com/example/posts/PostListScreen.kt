package com.example.posts

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.ioc.Navigator
import com.ioc.Screen
import com.ioc.inject

@Screen
@Composable
fun PostListScreen(
    route: PostList,
    repository: PostRepository = inject(),
    navigator: Navigator = inject()
) {
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .safeDrawingPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Posts")
            repository.all().forEach { post ->
                Button(
                    onClick = { navigator.open(PostDetails(post.id)) },
                    modifier = Modifier.testTag("example.posts.post${post.id}")
                ) {
                    Text(post.title)
                }
                Button(
                    onClick = { navigator.open(PostDetails(post.id, PostTab.COMMENTS)) },
                    modifier = Modifier.testTag("example.posts.comments${post.id}")
                ) {
                    Text("Comments of ${post.title}")
                }
            }
        }
    }
}
