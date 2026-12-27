package com.example.users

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
import androidx.lifecycle.ViewModel
import com.example.routes.Directory
import com.example.routes.UserDetails
import com.example.routes.UserList
import com.ioc.Navigator
import com.ioc.Screen
import com.ioc.inject

class UserListViewModel(val directory: Directory) : ViewModel()

@Screen
@Composable
fun UserListScreen(
    route: UserList,
    model: UserListViewModel = inject(),
    navigator: Navigator = inject()
) {
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .safeDrawingPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Users")
            model.directory.ids().forEach { userId ->
                Button(
                    onClick = { navigator.open(UserDetails(userId)) },
                    modifier = Modifier.testTag("example.navigation.user$userId")
                ) {
                    Text(model.directory.name(userId))
                }
            }
        }
    }
}
