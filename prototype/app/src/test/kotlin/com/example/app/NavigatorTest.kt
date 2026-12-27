package com.example.app

import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModel
import com.example.routes.UserList
import com.ioc.AppNavigation
import com.ioc.Navigator
import com.ioc.Route
import com.ioc.Screen
import com.ioc.inject
import kotlinx.serialization.Serializable
import kotlin.concurrent.thread
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Serializable
data class Step(val number: Int) : Route

val cleared = mutableListOf<Int>()

class StepViewModel(
    val route: Step,
    val navigator: Navigator
) : ViewModel() {
    override fun onCleared() {
        cleared.add(route.number)
    }
}

@Screen
@Composable
fun StepScreen(route: Step, model: StepViewModel = inject()) {
    Column {
        Text("Step ${route.number}")
        Button(onClick = { model.navigator.open(Step(route.number + 1)) }) {
            Text("Open")
        }
        Button(onClick = { model.navigator.replace(Step(route.number + 10)) }) {
            Text("Replace")
        }
        Button(onClick = { model.navigator.reset(Step(100)) }) {
            Text("Reset")
        }
        Button(onClick = { model.navigator.back() }) {
            Text("Back")
        }
        Button(onClick = { model.navigator.open(UserList) }) {
            Text("Users of the app")
        }
        Button(onClick = { model.navigator.open(Twice) }) {
            Text("Twice over")
        }
    }
}

@Serializable
data object Login : Route

@Screen(Login::class)
@Composable
fun LoginScreen() {
    Text("Login")
}

@Serializable
data object Twice : Route

class TwiceViewModel(val navigator: Navigator) : ViewModel()

@Screen(Twice::class)
@Composable
fun TwiceScreen(model: TwiceViewModel = inject()) {
    navigators.add(model.navigator)
    Column {
        Text("Twice")
        Button(onClick = {
            model.navigator.back()
            model.navigator.back()
        }) {
            Text("Back twice")
        }
        Button(onClick = { model.navigator.open(Step(1)) }) {
            Text("Cover")
        }
    }
}

private val navigators = mutableListOf<Navigator>()

@RunWith(RobolectricTestRunner::class)
class NavigatorTest {
    @get:Rule
    val compose = createComposeRule()

    private fun click(text: String) {
        compose.onNodeWithText(text).performClick()
        compose.waitForIdle()
    }

    private fun shown(text: String) {
        compose.onNodeWithText(text).assertIsDisplayed()
    }

    @Test
    fun `gives every call of AppNavigation its own stack`() {
        cleared.clear()
        var logged by mutableStateOf(true)
        compose.setContent {
            if (logged) {
                AppNavigation(start = Step(1))
            } else {
                AppNavigation(start = Login)
            }
        }
        click("Open")

        logged = false
        compose.waitForIdle()

        shown("Login")
        assertEquals(listOf(1, 2), cleared.sorted())

        logged = true
        compose.waitForIdle()

        shown("Step 1")
    }

    @Test
    fun `ignores back and replace of a screen that is not on top`() {
        navigators.clear()
        compose.setContent { AppNavigation(start = Twice) }
        val first = navigators.first()
        click("Cover")

        compose.runOnUiThread {
            first.back()
            first.replace(Login)
        }
        compose.waitForIdle()

        shown("Step 1")
    }

    @Test
    fun `goes back one screen when a screen asks twice`() {
        compose.setContent { AppNavigation(start = Step(1)) }
        click("Open")
        click("Twice over")

        click("Back twice")

        shown("Step 2")
    }

    @Test
    fun `asks for the main thread`() {
        navigators.clear()
        compose.setContent { AppNavigation(start = Twice) }
        val navigator = navigators.first()
        val calls = listOf<() -> Unit>(
            { navigator.open(Login) },
            { navigator.back() },
            { navigator.replace(Login) },
            { navigator.reset(Login) }
        )

        val messages = calls.map { call ->
            var thrown: Throwable? = null
            thread { thrown = runCatching(call).exceptionOrNull() }.join()
            return@map thrown?.message
        }

        assertEquals(List(4) { "Navigator works on the main thread only." }, messages)
        shown("Twice")
    }

    @Test
    fun `replaces, resets and goes back from a view model`() {
        cleared.clear()
        compose.setContent { AppNavigation(start = Step(1)) }

        click("Back")
        shown("Step 1")

        click("Open")
        click("Replace")
        shown("Step 12")
        assertEquals(listOf(2), cleared)

        click("Back")
        shown("Step 1")
        assertEquals(listOf(2, 12), cleared)

        click("Open")
        click("Open")
        click("Reset")
        shown("Step 100")
        assertEquals(listOf(1, 2, 3), cleared.drop(2).sorted())

        click("Back")
        shown("Step 100")

        click("Users of the app")
        shown("Users")
    }
}
