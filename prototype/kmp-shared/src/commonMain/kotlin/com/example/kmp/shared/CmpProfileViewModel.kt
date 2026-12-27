package com.example.kmp.shared

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import com.example.cmp.details.Instances
import com.example.cmp.details.logCleared

private const val COUNT = "count"

class CmpProfileViewModel(
    greeting: Greeting,
    private val instances: Instances,
    private val state: SavedStateHandle
) : ViewModel() {
    val text = greeting.text()
    val instance = instances.next()
    val count = state.getStateFlow(COUNT, 0)

    fun increase() {
        state[COUNT] = count.value + 1
    }

    override fun onCleared() {
        instances.cleared.add(instance)
        logCleared("onCleared CmpProfileViewModel $instance")
    }
}
