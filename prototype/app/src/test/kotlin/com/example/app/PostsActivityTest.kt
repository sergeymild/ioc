package com.example.app

import android.os.Bundle
import android.os.Parcel
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "h1200dp")
class PostsActivityTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private lateinit var controller: ActivityController<PostsActivity>

    @Before
    fun launch() {
        controller = Robolectric.buildActivity(PostsActivity::class.java).setup()
    }

    private fun click(tag: String) {
        compose.onNodeWithTag("example.posts.$tag").performClick()
        compose.waitForIdle()
    }

    private fun shown(tag: String, text: String) {
        compose.onNodeWithTag("example.posts.$tag").assertTextEquals(text)
    }

    private fun model(): String {
        val node = compose.onNodeWithTag("example.posts.model").fetchSemanticsNode()
        return node.config[SemanticsProperties.Text].single().text
    }

    @Test
    fun `gives every screen the arguments of its route and keeps the first view model`() {
        click("comments1")
        shown("arguments", "postId: 1, tab: COMMENTS")
        shown("content", "Nice\nThanks")
        val first = model()

        click("next")
        shown("arguments", "postId: 2, tab: TEXT")
        shown("content", "A composable describes the screen for a state.")
        assertNotEquals(first, model())

        click("goBack")
        shown("arguments", "postId: 1, tab: COMMENTS")
        assertEquals(first, model())
    }

    @Test
    fun `sends a comment that was written before rotation`() {
        click("comments2")
        click("write")
        compose.onNodeWithTag("example.posts.comment").performTextInput("Great post")

        controller.recreate()
        compose.waitForIdle()
        click("send")

        shown("content", "More, please\nGreat post")
    }

    @Test
    fun `keeps the view model through rotation`() {
        click("post2")
        val first = model()

        controller.recreate()
        compose.waitForIdle()

        shown("arguments", "postId: 2, tab: TEXT")
        assertEquals(first, model())
    }

    @Test
    fun `passes the arguments again after process death and keeps the saved state`() {
        click("comments2")
        click("like")
        val first = model()

        val state = Bundle()
        controller.saveInstanceState(state).pause().stop().destroy()
        val parcel = Parcel.obtain()
        parcel.writeBundle(state)
        parcel.setDataPosition(0)
        val restored = checkNotNull(parcel.readBundle(javaClass.classLoader))
        parcel.recycle()
        controller = Robolectric.buildActivity(PostsActivity::class.java).setup(restored)
        compose.waitForIdle()

        shown("arguments", "postId: 2, tab: COMMENTS")
        shown("like", "Likes: 1")
        assertNotEquals(first, model())
    }
}
