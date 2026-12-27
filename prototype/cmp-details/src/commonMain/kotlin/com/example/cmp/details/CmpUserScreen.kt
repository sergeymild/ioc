package com.example.cmp.details

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.ioc.Navigator
import com.ioc.Screen
import com.ioc.inject

@Screen
@Composable
fun CmpUserScreen(
    route: CmpUser,
    model: CmpUserViewModel = inject(),
    navigator: Navigator = inject()
) {
    val count by model.count.collectAsState()
    Column {
        Line("userId: ${route.userId}", "user.id")
        Line("ViewModel instance: ${model.instance}", "user.instance")
        Line("Count: $count", "user.count", model::increase)
        Line("Back", "user.back", navigator::back)
    }
}
