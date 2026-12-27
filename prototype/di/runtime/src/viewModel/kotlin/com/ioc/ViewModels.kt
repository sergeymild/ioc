package com.ioc

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlin.reflect.KClass

fun <T : ViewModel> viewModel(owner: Any, type: KClass<T>, create: (CreationExtras?) -> T): T {
    val keyed = owner as? KeyedOwner
    val store = keyed?.owner ?: owner
    if (store !is ViewModelStoreOwner) {
        return create(null)
    }
    val factory = viewModelFactory {
        addInitializer(type) { create(this) }
    }
    val provider = ViewModelProvider.create(store, factory)
    if (keyed == null) {
        return provider[type]
    }
    return provider["${type.qualifiedName}:${keyed.key}", type]
}
