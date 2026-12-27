package com.ioc

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.serialization.saved
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.savedstate.compose.serialization.serializers.SnapshotStateListSerializer
import androidx.savedstate.serialization.SavedStateConfiguration
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Polymorphic
import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import kotlin.reflect.KClass
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

private const val PAGES = "pages"

private val SCREEN = CreationExtras.Key<ScreenOwner>()

private val LocalNavigator = staticCompositionLocalOf<Navigator?> { null }

@Composable
fun AppNavigation(start: Route) {
    error("AppNavigation() was not replaced, apply the com.ioc.di Gradle plugin to this module.")
}

@Composable
fun screenNavigation(start: Route, screens: () -> List<AppScreen>, place: String) {
    val preview = LocalInspectionMode.current
    val id = rememberSaveable { randomId() }
    val stack = viewModel(key = id) {
        created(place, preview) { ScreenStack(createSavedStateHandle(), screens(), start) }
    }
    NavDisplay(
        backStack = stack.pages,
        onBack = stack::back,
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator()
        ),
        entryProvider = { page ->
            return@NavDisplay NavEntry(page, page.id) {
                ScreenContent(stack, it)
            }
        }
    )
}

private fun <T> created(place: String, preview: Boolean, create: () -> T): T {
    try {
        return create()
    } catch (error: Throwable) {
        if (!preview) {
            throw error.explained("the screens of AppNavigation", place)
        }
        val message = "AppNavigation() does not work in a preview: $place. Preview one of its screens instead."
        throw IllegalStateException(message, error)
    }
}

@Composable
fun injectedNavigator(place: String): Navigator {
    return checkNotNull(LocalNavigator.current) {
        "No Navigator for $place. inject() of a Navigator works inside AppNavigation, " +
            "pass it as an argument in a preview or a test."
    }
}

fun <T : Route> screenRoute(extras: CreationExtras?, type: KClass<T>): T {
    val route = extras?.get(SCREEN)?.route
    check(type.isInstance(route)) { "The route ${type.qualifiedName} is only available inside its screen." }
    @Suppress("UNCHECKED_CAST")
    return route as T
}

fun screenNavigator(extras: CreationExtras?): Navigator {
    return checkNotNull(extras?.get(SCREEN)) { "Navigator is only available inside AppNavigation." }.navigator
}

@Composable
private fun ScreenContent(stack: ScreenStack, page: Page) {
    val parent = checkNotNull(LocalViewModelStoreOwner.current)
    val owner = remember(parent) { ScreenOwner(parent, page.route, PageNavigator(stack, page.id)) }
    CompositionLocalProvider(LocalViewModelStoreOwner provides owner, LocalNavigator provides owner.navigator) {
        stack.screen(page.route).content(page.route)
    }
}

@Serializable
private class Page(
    val id: String,
    @Polymorphic
    val route: Route
)

private class ScreenStack(
    handle: SavedStateHandle,
    screens: List<AppScreen>,
    start: Route
) : ViewModel(), Navigator {
    private val screens = screens.associateBy { it.route }
    var pages: SnapshotStateList<Page> by handle.saved(
        serializer = SnapshotStateListSerializer(Page.serializer()),
        key = PAGES,
        configuration = SavedStateConfiguration { serializersModule = routes(screens) }
    ) {
        mutableStateListOf(page(start))
    }
        private set

    init {
        try {
            pages
        } catch (e: RuntimeException) {
            warn("The saved back stack cannot be read, it starts over.", e)
            pages = mutableStateListOf(page(start))
        }
    }

    fun screen(route: Route): AppScreen {
        return checkNotNull(screens[route::class]) { "No screen for the route ${route::class.qualifiedName}." }
    }

    fun isTop(id: String): Boolean {
        checkMainThread()
        return pages.last().id == id
    }

    override fun open(route: Route) {
        checkMainThread()
        pages.add(page(route))
    }

    override fun back() {
        checkMainThread()
        if (pages.size > 1) {
            pages.removeAt(pages.lastIndex)
        }
    }

    override fun replace(route: Route) {
        checkMainThread()
        pages[pages.lastIndex] = page(route)
    }

    override fun reset(route: Route) {
        checkMainThread()
        pages.add(page(route))
        pages.removeRange(0, pages.lastIndex)
    }

    private fun checkMainThread() {
        check(isMainThread()) { "Navigator works on the main thread only." }
    }

    private fun page(route: Route): Page {
        screen(route)
        return Page(randomId(), route)
    }
}

@OptIn(ExperimentalUuidApi::class)
private fun randomId(): String {
    return Uuid.random().toString()
}

private class PageNavigator(
    private val stack: ScreenStack,
    private val id: String
) : Navigator by stack {
    override fun back() {
        if (stack.isTop(id)) {
            stack.back()
        }
    }

    override fun replace(route: Route) {
        if (stack.isTop(id)) {
            stack.replace(route)
        }
    }
}

@Suppress("UNCHECKED_CAST")
private fun routes(screens: List<AppScreen>): SerializersModule {
    return SerializersModule {
        polymorphic(Route::class) {
            screens.forEach { subclass(it.route as KClass<Route>, it.serializer as KSerializer<Route>) }
        }
    }
}

private class ScreenOwner(
    private val parent: ViewModelStoreOwner,
    val route: Route,
    val navigator: Navigator
) : ViewModelStoreOwner by parent, HasDefaultViewModelProviderFactory {
    private val defaults = parent as HasDefaultViewModelProviderFactory

    override val defaultViewModelProviderFactory: ViewModelProvider.Factory
        get() = defaults.defaultViewModelProviderFactory

    override val defaultViewModelCreationExtras: CreationExtras
        get() = MutableCreationExtras(defaults.defaultViewModelCreationExtras).also { it[SCREEN] = this }
}
