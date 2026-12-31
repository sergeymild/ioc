package com.example.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.example.api.Offline
import com.example.api.UserRepo
import com.example.api.label
import com.ioc.inject

@Composable
fun ComposeScreen(
    model: CounterViewModel = inject(),
    repo: UserRepo = inject(),
    @Offline offline: UserRepo = inject(),
    report: Lazy<Report> = inject(),
    greeting: GreetingViewModel = injectGreetingViewModel("Hello")
) {
    var count by rememberSaveable { mutableIntStateOf(0) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Fact("ViewModel", label("CounterViewModel", model), "example.compose.model")
        Fact("The repository inside the ViewModel", model.repo.userName(), "example.compose.modelRepo")
        Fact("ViewModel with a value from the screen", greeting.text, "example.compose.greeting")
        Fact("Repository", repo.userName(), "example.compose.repo")
        Fact("Repository object", label("Repository", repo), "example.compose.repoObject")
        Fact("@Offline repository", offline.userName(), "example.compose.offline")
        Fact(
            "Lazy report",
            if (count > 0) report.value.title() else "not asked for yet",
            "example.compose.report"
        )
        Action("Count: $count", "example.compose.count") { count++ }
    }
}
