package com.ioc

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.CreationExtras

fun savedStateHandle(extras: CreationExtras?): SavedStateHandle {
    return extras?.createSavedStateHandle() ?: SavedStateHandle()
}
