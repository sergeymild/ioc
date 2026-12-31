package com.example.app

import android.os.Bundle
import android.os.Parcel
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.example.routes.Directory
import com.ioc.AppNavigation
import com.ioc.Navigator
import com.ioc.Route
import com.ioc.Screen
import com.ioc.inject
import kotlinx.serialization.Serializable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

enum class Tab { INFO, ORDERS }

@Serializable
data object Friends : Route

@Serializable
data class Friend(
    val userId: String,
    val page: Int,
    val tab: Tab
) : Route

class WholeRouteViewModel(
    val route: Friend,
    val directory: Directory
) : ViewModel()

class RouteFieldsViewModel(
    val userId: String,
    val page: Int,
    val tab: Tab,
    val state: SavedStateHandle,
    val directory: Directory,
    val navigator: Navigator
) : ViewModel()

private val wholes = mutableListOf<WholeRouteViewModel>()
private val fields = mutableListOf<RouteFieldsViewModel>()

@Screen(Friends::class)
@Composable
fun FriendsScreen(navigator: Navigator = inject()) {
    Button(onClick = { navigator.open(Friend("1", 7, Tab.ORDERS)) }) {
        Text("Open the first")
    }
}

@Screen
@Composable
fun FriendScreen(
    route: Friend,
    whole: WholeRouteViewModel = inject(),
    model: RouteFieldsViewModel = injectRouteFieldsViewModel(route.userId, route.page, route.tab)
) {
    wholes.add(whole)
    fields.add(model)
    Column {
        Text("Route: ${whole.directory.name(whole.route.userId)} ${whole.route.page} ${whole.route.tab}")
        Text("Fields: ${model.directory.name(model.userId)} ${model.page} ${model.tab}")
        Button(onClick = { model.navigator.open(Friend("2", 8, Tab.INFO)) }) {
            Text("Open the second")
        }
    }
}

class FriendsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AppNavigation(start = Friends)
        }
    }
}

@RunWith(RobolectricTestRunner::class)
class RouteArgumentsTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val controller = Robolectric.buildActivity(FriendsActivity::class.java)

    @Before
    fun launch() {
        wholes.clear()
        fields.clear()
        controller.setup()
        click("Open the first")
    }

    private fun click(text: String) {
        compose.onNodeWithText(text).performClick()
        compose.waitForIdle()
    }

    private fun shown(user: String) {
        compose.onNodeWithText("Route: $user").assertIsDisplayed()
        compose.onNodeWithText("Fields: $user").assertIsDisplayed()
    }

    @Test
    fun `gives every screen a view model with the arguments of its route`() {
        shown("Alice 7 ORDERS")
        val whole = wholes.last()
        val model = fields.last()

        click("Open the second")

        shown("Bob 8 INFO")
        assertNotSame(whole, wholes.last())
        assertNotSame(model, fields.last())

        controller.get().onBackPressedDispatcher.onBackPressed()
        compose.waitForIdle()

        shown("Alice 7 ORDERS")
        assertSame(whole, wholes.last())
        assertSame(model, fields.last())
    }

    @Test
    fun `keeps the view models with their arguments through rotation`() {
        val whole = wholes.last()
        val model = fields.last()

        controller.recreate()
        compose.waitForIdle()

        shown("Alice 7 ORDERS")
        assertSame(whole, wholes.last())
        assertSame(model, fields.last())
    }

    @Test
    fun `passes the arguments again after process death`() {
        val model = fields.last()
        model.state["note"] = "kept"
        val state = Bundle()
        controller.saveInstanceState(state).pause().stop().destroy()
        val parcel = Parcel.obtain()
        parcel.writeBundle(state)
        parcel.setDataPosition(0)
        val restored = checkNotNull(parcel.readBundle(javaClass.classLoader))
        parcel.recycle()

        Robolectric.buildActivity(FriendsActivity::class.java).setup(restored)
        compose.waitForIdle()

        shown("Alice 7 ORDERS")
        assertNotSame(model, fields.last())
        assertEquals("kept", fields.last().state["note"])
    }
}
