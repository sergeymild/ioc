package com.ioc.compiler

import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.GeneratedDeclarationKey
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

val INDEX_PACKAGE = FqName("ioc.index")
const val MODULE_PREFIX = "M_"
const val TEST_MODULE_PREFIX = "T_"
val ENTRY = CallableId(INDEX_PACKAGE, Name.identifier("entry"))
val ERROR = CallableId(FqName("kotlin"), Name.identifier("error"))

val DEPENDENCY = FqName("com.ioc.Dependency")
val INJECT = FqName("com.ioc.Inject")
val SINGLETON = FqName("com.ioc.Singleton")
val QUALIFIER = FqName("com.ioc.Qualifier")
val PASSED_ARGUMENTS = FqName("com.ioc.PassedArguments")
val RETENTION = FqName("kotlin.annotation.Retention")
val ARRAY = FqName("kotlin.Array")
val LAZY = FqName("kotlin.Lazy")
val VOLATILE = ClassId.topLevel(FqName("kotlin.jvm.Volatile"))
val LAZY_FUNCTION = CallableId(FqName("kotlin"), Name.identifier("lazy"))
val INDEX_ENTRY = ClassId.topLevel(FqName("com.ioc.IndexEntry"))
val INDEX_PROVIDER = ClassId.topLevel(FqName("com.ioc.IndexProvider"))
val TEST_CODE = ClassId.topLevel(FqName("com.ioc.TestCode"))
val FLEXIBLE_NULLABILITY = FqName("kotlin.internal.ir.FlexibleNullability")
val FLEXIBLE_ARRAY_VARIANCE = FqName("kotlin.internal.ir.FlexibleArrayElementVariance")
val JVM_NAME = FqName("kotlin.jvm.JvmName")
val STORED_QUALIFIERS = ClassId.topLevel(FqName("com.ioc.StoredQualifiers"))
val INDEX_CALLS = ClassId.topLevel(FqName("com.ioc.IndexCalls"))
val COMPOSE_INJECT = CallableId(FqName("com.ioc"), Name.identifier("inject"))
val GENERATED_INJECT = CallableId(FqName("com.ioc"), Name.identifier("injectGenerated"))
val COMPOSE_INJECTED = CallableId(FqName("com.ioc"), Name.identifier("injected"))
val COMPOSE_VIEW_MODEL = CallableId(FqName("com.ioc"), Name.identifier("injectedViewModel"))
val GRAPH = ClassId.topLevel(FqName("com.ioc.generated.Graph"))
val REGISTRY = ClassId.topLevel(FqName("com.ioc.Registry"))
val EAGER_INITIALIZATION = ClassId.topLevel(FqName("kotlin.native.EagerInitialization"))
val VIEW_MODEL = FqName("androidx.lifecycle.ViewModel")
val VIEW_MODEL_STORE_OWNER = FqName("androidx.lifecycle.ViewModelStoreOwner")
val VIEW = FqName("android.view.View")
val ACTIVITY = FqName("android.app.Activity")
val FRAGMENT = FqName("androidx.fragment.app.Fragment")
val CONTEXT = ClassId.topLevel(FqName("android.content.Context"))
val SCREEN_CONTEXT = FqName("com.ioc.ScreenContext")
val GIVE_SCREEN_CONTEXT = CallableId(FqName("com.ioc"), Name.identifier("screenContext"))
val LOCAL_CONTEXT = CallableId(FqName("androidx.compose.ui.platform"), Name.identifier("LocalContext"))
val COMPOSE_INJECTED_ON_SCREEN = CallableId(FqName("com.ioc"), Name.identifier("injectedOnScreen"))
val GIVE_SCREEN_ACTIVITY = CallableId(FqName("com.ioc"), Name.identifier("screenActivity"))
val FRAGMENT_ACTIVITY = ClassId.topLevel(FqName("androidx.fragment.app.FragmentActivity"))
val SCREEN_VALUE = ClassId(FqName("com.ioc"), Name.identifier("ScreenValue"))
val IS_SCREEN_VALUE_SET = CallableId(FqName("com.ioc"), Name.identifier("isScreenValueSet"))
val APPLICATION = FqName("android.app.Application")
val ANDROID_TYPES = mapOf(
    ClassId.topLevel(FqName("android.content.Context")) to
        CallableId(FqName("com.ioc"), Name.identifier("androidContext")),
    ClassId.topLevel(APPLICATION) to CallableId(FqName("com.ioc"), Name.identifier("androidApplication"))
)
val SAVED_STATE_HANDLE = FqName("androidx.lifecycle.SavedStateHandle")
val CREATE_VIEW_MODEL = CallableId(FqName("com.ioc"), Name.identifier("viewModel"))
val VIEW_MODEL_OF_VIEW = ClassId(FqName("com.ioc"), Name.identifier("ViewModelOfView"))
val IS_VIEW_MODEL_SET = CallableId(FqName("com.ioc"), Name.identifier("isViewModelSet"))
val CREATE_SINGLETON = CallableId(FqName("com.ioc"), Name.identifier("singleton"))
val SINGLETON_LOCKS = ClassId(FqName("com.ioc"), Name.identifier("SingletonLocks"))
val REENTRANT_LOCK = ClassId(FqName("java.util.concurrent.locks"), Name.identifier("ReentrantLock"))
val CREATE_SAVED_STATE_HANDLE = CallableId(FqName("com.ioc"), Name.identifier("savedStateHandle"))
val IS_INITIALIZED = FqName("kotlin.isInitialized")
val ROUTE = FqName("com.ioc.Route")
val SCREEN = FqName("com.ioc.Screen")
val NAVIGATOR = FqName("com.ioc.Navigator")
val COMPOSABLE = FqName("androidx.compose.runtime.Composable")
val SERIALIZABLE = FqName("kotlinx.serialization.Serializable")
val APP_SCREEN = ClassId.topLevel(FqName("com.ioc.AppScreen"))
val APP_NAVIGATION = CallableId(FqName("com.ioc"), Name.identifier("AppNavigation"))
val SCREEN_NAVIGATION = CallableId(FqName("com.ioc"), Name.identifier("screenNavigation"))
val INJECTED_NAVIGATOR = CallableId(FqName("com.ioc"), Name.identifier("injectedNavigator"))
val SCREEN_ROUTE = CallableId(FqName("com.ioc"), Name.identifier("screenRoute"))
val SCREEN_NAVIGATOR = CallableId(FqName("com.ioc"), Name.identifier("screenNavigator"))
val SCREENS = Name.identifier("navigation-screens")
val LIST = ClassId.topLevel(FqName("kotlin.collections.List"))
val LIST_OF = CallableId(FqName("kotlin.collections"), Name.identifier("listOf"))

fun taken(values: List<String>, parameters: List<IrValueParameter>): List<IrValueParameter> {
    return values.mapNotNull { value -> parameters.find { it.name.asString() == value } }
}

fun generatedName(type: ClassId): String {
    return "inject" + type.relativeClassName.asString().replace(".", "")
}

data class IndexKey(val type: ClassId) : GeneratedDeclarationKey()

data class ProviderKey(val name: FqName) : GeneratedDeclarationKey()

data class FileKey(val path: String) : GeneratedDeclarationKey()

data object ModuleKey : GeneratedDeclarationKey()

data class Key(val type: ClassId, val qualifier: String?, val values: List<String> = emptyList())

fun unsupportedLazy(type: String): String {
    return "$type is not supported, Lazy<T> needs a class that the graph creates."
}

fun lazyGraphFunction(key: Key): Name {
    return Name.identifier("lazy-${graphFunction(key)}")
}

fun screenGraphFunction(key: Key, lazy: Boolean): Name {
    val function = if (lazy) lazyGraphFunction(key) else graphFunction(key)
    return Name.identifier("screen-$function")
}

fun graphFunction(key: Key): Name {
    val type = key.type.asString().replace('/', '$').replace('.', '$')
    val values = if (key.values.isEmpty()) "" else "--${key.values.joinToString("-")}"
    val qualifier = key.qualifier ?: return Name.identifier(type + values)
    val escaped = qualifier
        .replace(Regex("[^A-Za-z0-9.]")) { match ->
            return@replace match.value.map { "_%04x".format(it.code) }.joinToString("")
        }
        .replace('.', '$')
    return Name.identifier("$type-$escaped$values")
}
