package com.example.posts

import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

@Composable
fun CommentForm(
    draft: CommentDraft,
    model: CommentViewModel = injectCommentViewModel(draft)
) {
    OutlinedTextField(
        value = model.draft.text,
        onValueChange = { model.draft.text = it },
        modifier = Modifier.testTag("example.posts.comment")
    )
    Button(onClick = model::send, modifier = Modifier.testTag("example.posts.send")) {
        Text("Send")
    }
}
