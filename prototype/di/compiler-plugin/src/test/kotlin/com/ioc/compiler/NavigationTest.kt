@file:OptIn(ExperimentalCompilerApi::class)

package com.ioc.compiler

import com.tschuchort.compiletesting.JvmCompilationResult
import com.tschuchort.compiletesting.KotlinCompilation
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.lang.reflect.InvocationTargetException
import java.io.File

private const val IMPORTS = """import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.enableSavedStateHandles
import com.ioc.AppNavigation
import com.ioc.Navigator
import com.ioc.AppScreen
import com.ioc.Route
import com.ioc.Screen
import com.ioc.inject
import kotlinx.serialization.Serializable
"""

private const val HARNESS = """
class NoNodes : AbstractApplier<Unit>(Unit) {
    override fun insertTopDown(index: Int, instance: Unit) {}

    override fun insertBottomUp(index: Int, instance: Unit) {}

    override fun remove(index: Int, count: Int) {}

    override fun move(from: Int, to: Int, count: Int) {}

    override fun onClear() {}
}

fun composition(): Composition {
    return Composition(NoNodes(), Recomposer(kotlin.coroutines.EmptyCoroutineContext))
}

@Suppress("UNCHECKED_CAST")
fun screens(): List<AppScreen> {
    val graph = Class.forName("com.ioc.generated.Graph")
    return graph.getMethod("navigation-screens").invoke(null) as List<AppScreen>
}
"""

class NavigationTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun build(
        code: String,
        test: Boolean = false,
        directory: File = folder.root,
        library: JvmCompilationResult? = null,
        graph: Boolean = true,
        plugin: Boolean = true,
        multiplatform: Boolean = false
    ): JvmCompilationResult {
        return compile(
            IMPORTS + code.trimIndent() + HARNESS,
            directory,
            test,
            library,
            graph,
            compose = true,
            multiplatform = multiplatform,
            serialization = true,
            plugin = plugin
        )
    }

    private fun JvmCompilationResult.run(): Any? {
        assertEquals(messages, KotlinCompilation.ExitCode.OK, exitCode)
        return classLoader.loadClass("test.TestKt").getMethod("run").invoke(null)
    }

    @Test
    fun `replaces a main screen with a screen of another test code module`() {
        fun module(name: String, code: String, library: JvmCompilationResult? = null): JvmCompilationResult {
            return compile(
                IMPORTS + code,
                folder.newFolder(name),
                test = name == "fixtures",
                library = library,
                graph = false,
                name = "$name.kt",
                compose = true,
                serialization = true,
                header = "package $name"
            )
        }
        val main = module(
            "main",
            "\n@Serializable\ndata object Home : Route\n\n@Screen\n@Composable\nfun HomeScreen(route: Home) {\n}\n"
        )
        val fixtures = module(
            "fixtures",
            "\n@Screen\n@Composable\nfun FakeScreen(route: main.Home) {\n}\n",
            main
        )
        val directory = folder.newFolder("test")

        val result = compile(
            "",
            directory,
            test = true,
            library = main,
            compose = true,
            serialization = true,
            libraries = listOf(fixtures)
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        assertEquals("screen Home -> FakeScreen() (fixtures)", File(directory, "report.txt").readText())
    }

    @Test
    fun `opens a screen with its defaults and skips it like a handwritten call`() {
        val seen = build(
            """
            class Repo

            @Serializable
            data class Details(val id: String) : Route

            val seen = mutableListOf<String>()

            @Screen
            @Composable
            fun DetailsScreen(route: Details, repo: Repo = inject(), suffix: String = "!") {
                seen.add(route.id + suffix + repo.javaClass.simpleName)
            }

            fun run(): List<String> {
                val screen = screens().single()
                val composition = composition()
                val first = Details("1")
                fun show(route: Route, step: Int) {
                    composition.setContent {
                        step.toString()
                        screen.content(route)
                    }
                }
                show(first, 1)
                show(first, 2)
                show(Details("2"), 3)
                return seen
            }
            """
        ).run()

        assertEquals(listOf("1!Repo", "2!Repo"), seen)
    }

    @Test
    fun `recomposes a screen on a state change`() {
        val seen = build(
            """
            @Serializable
            data object Home : Route

            val seen = mutableListOf<Int>()
            var count by mutableStateOf(0)

            @Screen(Home::class)
            @Composable
            fun HomeScreen() {
                seen.add(count)
            }

            fun run(): List<Int> {
                val composition = composition()
                composition.setContent { screens().single().content(Home) }
                count = 1
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                composition.setContent { screens().single().content(Home) }
                return seen
            }
            """
        ).run()

        assertEquals(listOf(0, 1), seen)
    }

    private fun errors(result: JvmCompilationResult): List<String> {
        assertEquals(result.messages, KotlinCompilation.ExitCode.COMPILATION_ERROR, result.exitCode)
        return result.messages.lines()
            .filter { it.startsWith("e: ") }
            .map { it.replace(Regex("^e: (file://\\S+ )?"), "") }
    }

    private fun assertErrors(code: String, vararg expected: String, test: Boolean = false) {
        assertEquals(expected.toList(), errors(build(code + "\nfun run() {}", test)))
    }

    private fun report(name: String = "report.txt"): String {
        return File(folder.root, name).readText()
    }

    @Test
    fun `rejects a route without a screen`() {
        assertErrors(
            """
            @Serializable
            data object Home : Route
            """,
            "No screen for the route test.Home. Add a @Screen function for it."
        )
    }

    @Test
    fun `rejects two screens for one route`() {
        assertErrors(
            """
            @Serializable
            data object Home : Route

            @Screen
            @Composable
            fun First(route: Home) {
            }

            @Screen(Home::class)
            @Composable
            fun Second() {
            }
            """,
            "Several screens for the route test.Home: test.First(), test.Second()."
        )
    }

    @Test
    fun `rejects a view model with the route of another screen`() {
        assertErrors(
            """
            @Serializable
            data object Home : Route

            @Serializable
            data object Other : Route

            class Model(val route: Other) : ViewModel()

            @Screen
            @Composable
            fun HomeScreen(route: Home, model: Model = inject()) {
            }

            @Screen
            @Composable
            fun OtherScreen(route: Other) {
            }
            """,
            "The ViewModel test.Model asks for the route test.Other, but the screen test.HomeScreen() " +
                "opens test.Home. Requested by HomeScreen.model -> Model.route."
        )
    }

    @Test
    fun `rejects a generated function called by the screen of another route`() {
        assertErrors(
            """
            @Serializable
            data object Home : Route

            @Serializable
            data object Other : Route

            class Model(val route: Other, val id: String) : ViewModel()

            @OptIn(com.ioc.GeneratedInjectApi::class)
            @Composable
            @com.ioc.PassedArguments("id")
            fun injectModel(id: String, key: String? = null): Model {
                val model: Model = com.ioc.injectGenerated(id, key = key)
                return model
            }

            @Screen
            @Composable
            fun HomeScreen(route: Home) {
                injectModel("1")
            }

            @Screen
            @Composable
            fun OtherScreen(route: Other) {
                injectModel("2")
            }
            """,
            "The ViewModel test.Model asks for the route test.Other, but the screen test.HomeScreen() " +
                "opens test.Home. Requested by HomeScreen.injectModel -> Model.route."
        )
    }

    @Test
    fun `tells overloaded screens apart by their routes`() {
        val result = build(
            """
            @Serializable
            data object Home : Route

            @Serializable
            data object Other : Route

            class HomeModel(val route: Home) : ViewModel()

            class OtherModel(val route: Other) : ViewModel()

            @Screen
            @Composable
            fun Page(route: Home, model: HomeModel = inject()) {
            }

            @Screen
            @Composable
            fun Page(route: Other, model: OtherModel = inject()) {
            }

            fun run() {}
            """
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
    }

    @Test
    fun `checks every value a view model takes from its screen`() {
        assertErrors(
            """
            @Serializable
            data object Home : Route

            @Serializable
            data object Other : Route

            class Model(val navigator: Navigator, val route: Other) : ViewModel()

            @Screen
            @Composable
            fun HomeScreen(route: Home, model: Model = inject()) {
            }

            @Screen
            @Composable
            fun OtherScreen(route: Other) {
            }
            """,
            "The ViewModel test.Model asks for the route test.Other, but the screen test.HomeScreen() " +
                "opens test.Home. Requested by HomeScreen.model -> Model.route."
        )
    }

    @Test
    fun `finds the route of another screen behind an overload`() {
        assertErrors(
            """
            @Serializable
            data object Home : Route

            @Serializable
            data object Other : Route

            class Model(val route: Other) : ViewModel()

            @Screen
            @Composable
            fun Page(route: Home, model: Model = inject()) {
            }

            @Screen
            @Composable
            fun Page(route: Other) {
            }
            """,
            "The ViewModel test.Model asks for the route test.Other, but the screen test.Page() " +
                "opens test.Home. Requested by Page.model -> Model.route."
        )
    }

    @Test
    fun `rejects a private route`() {
        assertErrors(
            """
            @Serializable
            private data object Hidden : Route

            private class Holder {
                @Serializable
                data object Nested : Route
            }

            @Screen(Hidden::class)
            @Composable
            fun HiddenScreen() {
            }

            @Screen(Holder.Nested::class)
            @Composable
            fun NestedScreen() {
            }
            """,
            "test.HiddenScreen() needs a public or internal route, test.Hidden is private.",
            "test.NestedScreen() needs a public or internal route, test.Holder.Nested is private."
        )
    }

    @Test
    fun `rejects enum and generic routes`() {
        assertErrors(
            """
            enum class Tab : Route { FIRST }

            @Serializable
            data class Page<T>(val value: T) : Route
            """,
            "The route test.Tab is an enum, a route needs a class or object.",
            "The route test.Page is generic, a route cannot have type parameters."
        )
    }

    @Test
    fun `says that an enum in Screen is not a route class`() {
        val library = build(
            "enum class Tab : Route { FIRST }",
            directory = folder.newFolder("library"),
            graph = false,
            plugin = false
        )
        val result = compile(
            """
            import androidx.compose.runtime.Composable
            import com.ioc.Screen

            @Screen(test.Tab::class)
            @Composable
            fun TabScreen() {
            }
            """,
            folder.newFolder("app"),
            name = "App.kt",
            library = library,
            compose = true,
            serialization = true,
            header = "package app"
        )

        assertEquals(listOf("app.TabScreen() needs a route class or object, test.Tab is an enum."), errors(result))
    }

    @Test
    fun `reports an enum route with a screen once`() {
        assertErrors(
            """
            enum class Tab : Route { FIRST }

            @Screen
            @Composable
            fun TabScreen(route: Tab) {
            }

            @Screen(Tab::class)
            @Composable
            fun NamedScreen() {
            }
            """,
            "The route test.Tab is an enum, a route needs a class or object."
        )
    }

    @Test
    fun `names the screen around a local composable`() {
        assertErrors(
            """
            @Serializable
            data object Home : Route

            @Serializable
            data object Other : Route

            class Model(val route: Other) : ViewModel()

            @Screen
            @Composable
            fun HomeScreen(route: Home) {
                @Composable
                fun In(model: Model = inject()) {
                }
                In()
            }

            @Screen
            @Composable
            fun OtherScreen(route: Other) {
            }
            """,
            "The ViewModel test.Model asks for the route test.Other, but the screen test.HomeScreen() " +
                "opens test.Home. Requested by HomeScreen.In.model -> Model.route."
        )
    }

    @Test
    fun `does not support a lazy Navigator`() {
        assertErrors(
            """
            @Serializable
            data object Home : Route

            @Screen
            @Composable
            fun HomeScreen(route: Home, navigator: Lazy<Navigator> = inject()) {
            }
            """,
            "Lazy<T> does not support Navigator. Requested by HomeScreen.navigator. Take it without Lazy."
        )
    }

    @Test
    fun `rejects a view model with a route or a navigator outside a screen`() {
        assertErrors(
            """
            @Serializable
            data object Home : Route

            class Model(val route: Home) : ViewModel()

            class Moving(val navigator: Navigator) : ViewModel()

            class Activity : androidx.lifecycle.ViewModelStoreOwner {
                override val viewModelStore = androidx.lifecycle.ViewModelStore()

                @Inject
                lateinit var model: Model

                @Inject
                lateinit var moving: Moving
            }

            @Screen
            @Composable
            fun HomeScreen(route: Home) {
            }
            """,
            "The ViewModel test.Model asks for the route test.Home, only a screen has it. " +
                "Requested by Activity.model -> Model.route. Get it with inject() in a screen.",
            "The ViewModel test.Moving asks for a Navigator, only a screen has it. " +
                "Requested by Activity.moving -> Moving.navigator. Get it with inject() in a screen."
        )
    }

    @Test
    fun `rejects a route and a navigator outside a view model`() {
        assertErrors(
            """
            @Serializable
            data object Home : Route

            class Flow(val navigator: Navigator)

            @Screen
            @Composable
            fun HomeScreen(route: Home, flow: Flow = inject()) {
            }

            @Composable
            fun Title(route: Home = inject()) {
            }
            """,
            "Navigator is only available in a composable and in a ViewModel constructor. " +
                "Requested by HomeScreen.flow -> Flow.navigator.",
            "The route test.Home is only available in a ViewModel constructor of its screen. Requested by Title.route."
        )
    }

    @Test
    fun `rejects functions that cannot be screens`() {
        assertErrors(
            """
            @Serializable
            data object Home : Route

            @Screen
            fun Plain(route: Home) {
            }

            @Screen
            @Composable
            fun Nothing(title: String = "") {
            }

            @Screen
            @Composable
            fun Extra(route: Home, title: String) {
            }

            @Screen
            @Composable
            private fun Hidden(route: Home) {
            }

            object Screens {
                @Screen
                @Composable
                fun Member(route: Home) {
                }
            }

            @Screen(Route::class)
            @Composable
            fun Abstract() {
            }

            @Screen
            @Composable
            fun Route.Extension() {
            }
            """,
            "@Screen needs a @Composable function, test.Plain() is not one.",
            "test.Nothing() has no route. Add a parameter of its route class or name the class in @Screen.",
            "test.Extra() has the parameter title, which is neither its route nor has a default value. " +
                "Give it a default value, such as inject().",
            "@Screen needs a public or internal function, test.Hidden() is private.",
            "@Screen needs a top-level function, test.Screens.Member() is not one.",
            "test.Abstract() needs a route class or object, com.ioc.Route is abstract.",
            "@Screen does not support the extension, context or generic function test.Extension()."
        )
    }

    @Test
    fun `rejects a route that cannot be saved`() {
        assertErrors(
            """
            data class Details(val id: String) : Route
            """,
            "The route test.Details is not @Serializable, the back stack cannot be saved. Add @Serializable to it."
        )
    }

    @Test
    fun `rejects a route without the serialization plugin`() {
        val result = compile(
            IMPORTS + "@Serializable\ndata object Home : Route",
            folder.root,
            compose = true
        )

        assertEquals(
            listOf(
                "The route test.Home has no serializer. " +
                    "Apply the org.jetbrains.kotlin.plugin.serialization Gradle plugin to its module."
            ),
            errors(result)
        )
    }

    @Test
    fun `leaves navigation of a shared module to the graph of the program`() {
        val result = build(
            """
            @Serializable
            data object Home : Route

            @Composable
            fun App() {
                AppNavigation(Home)
            }
            """,
            graph = false,
            multiplatform = true
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
    }

    private fun navigationFailure(preview: Boolean): String? {
        val result = build(
            """
            @Serializable
            data object Home : Route

            class Owner :
                androidx.lifecycle.ViewModelStoreOwner,
                androidx.savedstate.SavedStateRegistryOwner,
                androidx.lifecycle.HasDefaultViewModelProviderFactory {
                override val viewModelStore = androidx.lifecycle.ViewModelStore()

                override val lifecycle: androidx.lifecycle.Lifecycle =
                    androidx.lifecycle.LifecycleRegistry.createUnsafe(this)

                private val controller = androidx.savedstate.SavedStateRegistryController.create(this)

                override val savedStateRegistry: androidx.savedstate.SavedStateRegistry
                    get() = controller.savedStateRegistry

                override val defaultViewModelProviderFactory = androidx.lifecycle.SavedStateViewModelFactory()

                override val defaultViewModelCreationExtras: androidx.lifecycle.viewmodel.CreationExtras
                    get() {
                        val extras = androidx.lifecycle.viewmodel.MutableCreationExtras()
                        extras[androidx.lifecycle.SAVED_STATE_REGISTRY_OWNER_KEY] = this
                        extras[androidx.lifecycle.VIEW_MODEL_STORE_OWNER_KEY] = this
                        return extras
                    }

                init {
                    controller.performRestore(null)
                    enableSavedStateHandles()
                }
            }

            @Composable
            fun App() {
                AppNavigation(Home)
            }

            fun run() {
                val owner = Owner()
                composition().setContent {
                    androidx.compose.runtime.CompositionLocalProvider(
                        androidx.compose.ui.platform.LocalInspectionMode provides $preview,
                        androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner provides owner
                    ) { App() }
                }
            }
            """,
            graph = false,
            multiplatform = true
        )
        val thrown = assertThrows(InvocationTargetException::class.java) { result.run() }
        return thrown.targetException.message
    }

    @Test
    fun `says that the program has no graph when AppNavigation needs one`() {
        assertEquals(
            "Cannot build the screens of AppNavigation, this program has no graph. Requested by App. " +
                "Set ioc { graph.set(true) } in the module that builds the framework or executable.",
            navigationFailure(preview = false)
        )
    }

    @Test
    fun `says that a preview cannot show AppNavigation of a shared module`() {
        assertEquals(
            "AppNavigation() does not work in a preview: App. Preview one of its screens instead.",
            navigationFailure(preview = true)
        )
    }

    @Test
    fun `keeps the stack trace of a warning without Android`() {
        val warn = Class.forName("com.ioc.Platform_jvmKt")
            .getMethod("warn", String::class.java, Throwable::class.java)
        val printed = ByteArrayOutputStream()
        val console = System.err
        System.setErr(PrintStream(printed))

        try {
            warn.invoke(null, "lost", IllegalStateException("cause"))
        } finally {
            System.setErr(console)
        }

        assertEquals(
            listOf("ioc: lost", "java.lang.IllegalStateException: cause"),
            printed.toString().lines().take(2)
        )
        assertTrue(printed.toString().lines()[2].startsWith("\tat "))
    }

    @Test
    fun `rejects navigation in a module without a graph`() {
        val result = build(
            """
            @Serializable
            data object Home : Route

            @Composable
            fun App() {
                AppNavigation(Home)
            }
            """,
            graph = false
        )

        assertEquals(
            listOf(
                "AppNavigation() is called in App, but this module has no graph. " +
                    "Call it in the module that has the graph, usually the app, or set ioc { graph.set(true) }."
            ),
            errors(result)
        )
    }

    @Test
    fun `lists the screens in the report and gives a view model its route and navigator`() {
        build(
            """
            @Serializable
            data class Details(val id: String) : Route

            class Model(val route: Details, val navigator: Navigator) : ViewModel()

            @Screen
            @Composable
            fun DetailsScreen(route: Details, model: Model = inject(), navigator: Navigator = inject()) {
            }

            fun run() {}
            """
        ).run()

        assertEquals(
            "DetailsScreen.model -> Model (test), ViewModel\n" +
                "Model.navigator -> Navigator of the screen\n" +
                "Model.route -> route Details of the screen\n" +
                "screen Details -> DetailsScreen() (test)",
            report()
        )
        assertEquals("3 injections, 1 objects, 1 screens", report("summary.txt"))
        assertEquals(
            "// DetailsScreen.model\n// ViewModel\n" +
                "fun model(details: Details, navigator: Navigator): Model = " +
                "Model(route = details, navigator = navigator)\n" +
                "\nfun screens(): List<AppScreen> = listOf(\n" +
                "    AppScreen(Details::class, Details.serializer()) { test.DetailsScreen(route = it) },\n)\n",
            report("Graph.kt")
        )
    }

    @Test
    fun `opens screens of another module`() {
        val library = build(
            """
            @Serializable
            data class Details(val id: String) : Route

            val seen = mutableListOf<String>()

            @Screen
            @Composable
            fun DetailsScreen(route: Details, suffix: String = "!") {
                seen.add(route.id + suffix)
            }
            """,
            directory = folder.newFolder("library"),
            graph = false
        )
        val result = compile(
            """
            import com.ioc.AppScreen

            @Suppress("UNCHECKED_CAST")
            fun run(): Any {
                val graph = Class.forName("com.ioc.generated.Graph")
                return (graph.getMethod("navigation-screens").invoke(null) as List<AppScreen>).map { it.route.simpleName }
            }
            """,
            folder.newFolder("app"),
            name = "App.kt",
            library = library,
            compose = true,
            serialization = true
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        assertEquals(listOf("Details"), result.classLoader.loadClass("test.AppKt").getMethod("run").invoke(null))
    }

    @Test
    fun `replaces a screen with a test one and allows a route without a screen in tests`() {
        val main = build(
            """
            @Serializable
            data object Home : Route

            @Screen(Home::class)
            @Composable
            fun HomeScreen() {
            }
            """,
            directory = folder.newFolder("main")
        )
        val result = compile(
            """
            import androidx.compose.runtime.Composable
            import com.ioc.AppScreen
            import com.ioc.Route
            import com.ioc.Screen
            import kotlinx.serialization.Serializable

            @Serializable
            data object Unused : Route

            @Serializable
            data object Extra : Route

            @Screen(test.Home::class)
            @Composable
            fun FakeHome() {
            }

            @Screen(Extra::class)
            @Composable
            fun ExtraScreen() {
            }
            """,
            folder.root,
            test = true,
            library = main,
            compose = true,
            serialization = true,
            header = "package fake"
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        assertEquals("screen Extra -> ExtraScreen() (fake)\nscreen Home -> FakeHome() (fake)", report())
    }
}
