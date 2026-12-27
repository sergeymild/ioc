package com.example.kmp.shared

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.example.cmp.details.CmpUser
import com.example.cmp.details.Line
import com.ioc.Navigator
import com.ioc.Screen
import com.ioc.inject

@Screen
@Composable
fun CmpProfileScreen(
    route: CmpProfile,
    model: CmpProfileViewModel = inject(),
    navigator: Navigator = inject()
) {
    val count by model.count.collectAsState()
    Column {
        Line(model.text, "profile.text")
        Line("ViewModel instance: ${model.instance}", "profile.instance")
        Line("Count: $count", "profile.count", model::increase)
        Line("Open Alice", "profile.alice") { navigator.open(CmpUser("1")) }
        Line("Open Bob", "profile.bob") { navigator.open(CmpUser("2")) }
    }
}
