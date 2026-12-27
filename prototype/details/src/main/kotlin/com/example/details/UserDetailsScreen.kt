package com.example.details

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import com.example.api.journal
import com.example.api.label
import com.example.routes.Directory
import com.example.routes.UserDetails
import com.ioc.Navigator
import com.ioc.Screen
import com.ioc.inject

class UserDetailsViewModel(
    val route: UserDetails,
    private val directory: Directory
) : ViewModel() {
    val name = directory.name(route.userId)
    val other = directory.ids().first { it != route.userId }
    val otherName = directory.name(other)

    override fun onCleared() {
        journal("Cleared ${label("UserDetailsViewModel", this)} of user ${route.userId}")
    }
}

@Screen
@Composable
fun UserDetailsScreen(
    route: UserDetails,
    model: UserDetailsViewModel = inject(),
    navigator: Navigator = inject()
) {
    var count by rememberSaveable { mutableIntStateOf(0) }
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .safeDrawingPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("userId: ${route.userId}", Modifier.testTag("example.navigation.userId"))
            Text("Name: ${model.name}")
            Text(
                "ViewModel instance: ${label("UserDetailsViewModel", model)}",
                Modifier.testTag("example.navigation.model")
            )
            Button(onClick = { count++ }, modifier = Modifier.testTag("example.navigation.count")) {
                Text("Count: $count")
            }
            Button(
                onClick = { navigator.open(UserDetails(model.other)) },
                modifier = Modifier.testTag("example.navigation.other")
            ) {
                Text("Open ${model.otherName}")
            }
        }
    }
}
