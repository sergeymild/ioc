package com.example.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.runtime.Composable
import com.ioc.AppNavigation
import com.ioc.Navigator
import com.ioc.Route
import com.ioc.Screen
import com.ioc.inject
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

object DateSerializer : KSerializer<LocalDate> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("date", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: LocalDate) {
        encoder.encodeString(value.toString())
    }

    override fun deserialize(decoder: Decoder): LocalDate {
        return LocalDate.parse(decoder.decodeString())
    }
}

@Serializable
data object Calendar : Route

@Serializable
data class Day(
    @Serializable(with = DateSerializer::class)
    val date: LocalDate
) : Route

@Screen(Calendar::class)
@Composable
fun CalendarScreen(navigator: Navigator = inject()) {
    Button(onClick = { navigator.open(Day(LocalDate.of(2026, 12, 25))) }) {
        Text("Open the day")
    }
}

@Screen
@Composable
fun DayScreen(route: Day) {
    Text("Day ${route.date}")
}

class CalendarActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AppNavigation(start = Calendar)
        }
    }
}

@RunWith(RobolectricTestRunner::class)
class OwnSerializerNavigationTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Test
    fun `starts over when an own serializer cannot read the saved route`() {
        val controller = Robolectric.buildActivity(CalendarActivity::class.java).setup()
        compose.onNodeWithText("Open the day").performClick()
        compose.onNodeWithText("Day 2026-12-25").assertIsDisplayed()
        val state = Bundle()
        controller.saveInstanceState(state).pause().stop().destroy()
        val saved = bundles(state).filter { it.getString("date") != null }
        saved.single().putString("date", "yesterday")

        Robolectric.buildActivity(CalendarActivity::class.java).setup(state)
        compose.waitForIdle()

        compose.onNodeWithText("Open the day").assertIsDisplayed()
    }
}
