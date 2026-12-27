package com.example.cmp.details

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel

private const val COUNT = "count"

class CmpUserViewModel(
    val route: CmpUser,
    private val instances: Instances,
    private val state: SavedStateHandle
) : ViewModel() {
    val instance = instances.next()
    val count = state.getStateFlow(COUNT, 0)

    fun increase() {
        state[COUNT] = count.value + 1
    }

    override fun onCleared() {
        instances.cleared.add(instance)
        logCleared("onCleared CmpUserViewModel ${route.userId} $instance")
    }
}
