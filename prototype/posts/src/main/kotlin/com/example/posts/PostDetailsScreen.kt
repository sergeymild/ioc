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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.api.label
import com.ioc.Navigator
import com.ioc.Screen
import com.ioc.inject

@Screen
@Composable
fun PostDetailsScreen(
    route: PostDetails,
    model: PostDetailsViewModel = injectPostDetailsViewModel(route.postId, route.tab),
    navigator: Navigator = inject()
) {
    val likes by model.likes.collectAsState()
    var commenting by rememberSaveable { mutableStateOf(false) }
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .safeDrawingPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(onClick = { navigator.back() }, modifier = Modifier.testTag("example.posts.goBack")) {
                Text("Back")
            }
            Text("postId: ${model.postId}, tab: ${model.tab}", Modifier.testTag("example.posts.arguments"))
            Text(model.post.title)
            val content = when (model.tab) {
                PostTab.TEXT -> model.post.text
                PostTab.COMMENTS -> model.post.comments.joinToString("\n")
            }
            Text(content, Modifier.testTag("example.posts.content"))
            Text(
                "ViewModel instance: ${label("PostDetailsViewModel", model)}",
                Modifier.testTag("example.posts.model")
            )
            Button(onClick = model::like, modifier = Modifier.testTag("example.posts.like")) {
                Text("Likes: $likes")
            }
            Button(
                onClick = { navigator.open(PostDetails(model.next.id)) },
                modifier = Modifier.testTag("example.posts.next")
            ) {
                Text("Open ${model.next.title}")
            }
            Button(onClick = { commenting = !commenting }, modifier = Modifier.testTag("example.posts.write")) {
                Text("Write a comment")
            }
            if (commenting) {
                CommentForm(remember { CommentDraft(model.postId) })
            }
        }
    }
}
