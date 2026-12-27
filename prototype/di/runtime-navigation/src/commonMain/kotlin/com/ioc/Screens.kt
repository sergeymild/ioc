package com.ioc

import androidx.compose.runtime.Composable
import kotlinx.serialization.KSerializer
import kotlin.reflect.KClass

interface Route

@Target(AnnotationTarget.FUNCTION)
annotation class Screen(val route: KClass<out Route> = Route::class)

interface Navigator {
    fun open(route: Route)

    fun back()

    fun replace(route: Route)

    fun reset(route: Route)
}

class AppScreen(
    val route: KClass<out Route>,
    val serializer: KSerializer<out Route>,
    val content: @Composable (Route) -> Unit
)
