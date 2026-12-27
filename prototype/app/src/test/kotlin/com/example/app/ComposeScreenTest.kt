package com.example.app

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.api.UserRepo
import com.example.api.journal
import com.example.compose.ComposeScreen
import com.example.compose.Report
import com.ioc.Qualifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

class FakeReport : Report {
    init {
        journal("FakeReport created")
    }

    override fun title(): String {
        return "from the test graph"
    }
}

@Qualifier("hand")
class HandRepo : UserRepo {
    override fun userName(): String {
        return "passed by hand"
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "h1200dp")
class ComposeScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private fun shown(tag: String, text: String) {
        compose.onNodeWithTag(tag).assertIsDisplayed().assertTextEquals(text)
    }

    @Test
    fun `takes a fake passed by hand and a fake of the test graph`() {
        compose.setContent { ComposeScreen(repo = HandRepo()) }

        shown("example.compose.repo", "passed by hand")
        shown("example.compose.report", "not asked for yet")

        compose.onNodeWithText("Count: 0").performClick()

        compose.onNodeWithText("Count: 1").assertIsDisplayed()
        shown("example.compose.report", "from the test graph")
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "h1200dp")
class ComposeActivityTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComposeActivity>()

    private fun text(tag: String): String {
        val node = compose.onNodeWithTag(tag).fetchSemanticsNode()
        return node.config[SemanticsProperties.Text].single().text
    }

    @Test
    fun `keeps dependencies through recomposition and the view model through recreation`() {
        val model = text("example.compose.model")
        val repo = text("example.compose.repoObject")

        compose.onNodeWithText("Hello, user").assertIsDisplayed()

        compose.onNodeWithText("Count: 0").performClick()

        assertEquals(model, text("example.compose.model"))
        assertEquals(repo, text("example.compose.repoObject"))

        compose.activityRule.scenario.recreate()

        compose.onNodeWithText("Count: 1").assertIsDisplayed()
        assertEquals(model, text("example.compose.model"))
        assertNotEquals(repo, text("example.compose.repoObject"))
    }
}
