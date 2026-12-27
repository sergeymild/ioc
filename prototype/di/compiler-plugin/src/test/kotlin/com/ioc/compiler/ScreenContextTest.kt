@file:OptIn(ExperimentalCompilerApi::class)

package com.ioc.compiler

import com.tschuchort.compiletesting.JvmCompilationResult
import com.tschuchort.compiletesting.KotlinCompilation
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.URLClassLoader

private const val DIALOGS = "class ThemedDialogs(@ScreenContext val context: Context)\n"

class ScreenContextTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val compose by lazy {
        compile(
            "",
            folder.newFolder("compose"),
            graph = false,
            packages = mapOf(
                "androidx.compose.ui.platform" to "val LocalContext = " +
                    "androidx.compose.runtime.staticCompositionLocalOf<android.content.Context> { TODO() }"
            ),
            header = "package stubs",
            plugin = false,
            library = android
        )
    }

    private val android by lazy {
        compile(
            "",
            folder.newFolder("android"),
            graph = false,
            packages = mapOf(
                "android.content" to "abstract class Context\n\n" +
                    "open class ContextWrapper : Context()\n\n" +
                    "abstract class BroadcastReceiver\n\n" +
                    "abstract class ContentProvider",
                "android.app" to "open class Application : android.content.ContextWrapper() {\n" +
                    "    open fun onCreate() {\n    }\n}\n\n" +
                    "open class Activity : android.content.ContextWrapper()\n\n" +
                    "open class Service : android.content.ContextWrapper()\n\n" +
                    "open class ListActivity : Activity()",
                "androidx.fragment.app" to "open class Fragment {\n" +
                    "    fun getContext(): android.content.Context? {\n        return null\n    }\n}\n\n" +
                    "open class FragmentActivity : androidx.activity.ComponentActivity()",
                "androidx.activity" to "open class ComponentActivity : android.app.Activity()",
                "android.view" to "open class View {\n" +
                    "    fun getContext(): android.content.Context? {\n        return null\n    }\n}"
            ),
            header = "package stubs",
            plugin = false
        )
    }

    private fun build(code: String, test: Boolean = false, composable: Boolean = false): JvmCompilationResult {
        val imports = "package test\n\n" +
            "import android.app.Activity\n" +
            "import android.app.Application\n" +
            "import android.content.Context\n" +
            "import androidx.fragment.app.Fragment\n" +
            "import com.ioc.ScreenContext"
        if (!composable) {
            return compile(code, folder.newFolder(), test, library = android, header = imports)
        }
        return compile(
            code,
            folder.newFolder(),
            test,
            header = "$imports\nimport androidx.compose.runtime.Composable\nimport com.ioc.inject",
            compose = true,
            libraries = listOf(android, compose)
        )
    }

    private fun load(name: String, vararg modules: JvmCompilationResult): Class<*> {
        val urls = modules.map { it.outputDirectory.toURI().toURL() }
        return URLClassLoader(urls.toTypedArray(), javaClass.classLoader).loadClass("test.$name")
    }

    private fun report(result: JvmCompilationResult, name: String): String {
        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        return File(result.outputDirectory.parentFile, name).readText()
    }

    private fun assertError(expected: String, code: String, test: Boolean = false, composable: Boolean = false) {
        val result = build(code, test, composable)

        assertEquals(result.messages, KotlinCompilation.ExitCode.COMPILATION_ERROR, result.exitCode)
        assertEquals(
            result.messages,
            listOf("e: $expected"),
            result.messages.lines().filter { it.startsWith("e: ") }
        )
    }

    @Test
    fun `gives the context of the screen down the chain and keeps the application for Context`() {
        val result = build(
            DIALOGS + """
            class Presenter(val dialogs: ThemedDialogs, val context: Context)

            class Router(val presenter: Presenter, val later: Lazy<ThemedDialogs>)

            class Title

            @Dependency
            fun title(dialogs: ThemedDialogs): Title {
                return Title()
            }

            class Plain

            class Screen : Activity() {
                @Inject
                lateinit var router: Router

                @Inject
                lateinit var plain: Plain

                @Inject
                @ScreenContext
                lateinit var context: Context

                @Inject
                lateinit var title: Title

                @Inject
                lateinit var later: Lazy<ThemedDialogs>
            }

            class Page : Fragment() {
                @Inject
                lateinit var dialogs: ThemedDialogs
            }

            abstract class Base : android.view.View() {
                @Inject
                lateinit var dialogs: ThemedDialogs
            }

            class Label : Base()
            """
        )

        assertEquals(
            """
            Base.dialogs -> ThemedDialogs (test)
            Page.dialogs -> ThemedDialogs (test)
            Presenter.context -> androidContext() (com.ioc)
            Presenter.dialogs -> ThemedDialogs (test)
            Router.later -> lazy ThemedDialogs (test)
            Router.presenter -> Presenter (test)
            Screen.context -> @ScreenContext screenContext() (com.ioc)
            Screen.later -> lazy ThemedDialogs (test)
            Screen.plain -> Plain (test)
            Screen.router -> Router (test)
            Screen.title -> title() (test)
            ThemedDialogs.context -> @ScreenContext screenContext() (com.ioc)
            title.dialogs -> ThemedDialogs (test)
            """.trimIndent(),
            report(result, "report.txt")
        )
        val graph = report(result, "Graph.kt")
        val expected = listOf(
            "fun screenContext(screen: Context): Context = com.ioc.screenContext(screen)",
            "fun themedDialogs(screen: Context): ThemedDialogs = ThemedDialogs(context = screenContext(screen))",
            "fun router(screen: Context): Router = " +
                "Router(presenter = presenter(screen), later = lazy { themedDialogs(screen) })",
            "fun plain(): Plain = Plain()",
            "fun title(screen: Context): Title = test.title(dialogs = themedDialogs(screen))"
        )
        for (line in expected) {
            assertEquals(graph, true, graph.lines().contains(line))
        }
    }

    @Test
    fun `gives a composable the context of its place`() {
        val result = build(
            DIALOGS + """
            class Plain

            @Composable
            fun Title() {
                val dialogs: ThemedDialogs = inject()
                val later: Lazy<ThemedDialogs> = inject()
                val plain: Plain = inject()
                @ScreenContext val context: Context = inject()
            }
            """,
            composable = true
        )

        assertEquals(
            """
            ThemedDialogs.context -> @ScreenContext screenContext() (com.ioc)
            Title.context -> @ScreenContext screenContext() (com.ioc)
            Title.dialogs -> ThemedDialogs (test)
            Title.later -> lazy ThemedDialogs (test)
            Title.plain -> Plain (test)
            """.trimIndent(),
            report(result, "report.txt")
        )
    }

    @Test
    fun `does not let a singleton or a ViewModel keep the context of a composable`() {
        assertError(
            "test.ThemedDialogs needs the context of a screen, but the @Singleton class test.Router keeps it. " +
                "Requested by Title.router -> Router.dialogs -> ThemedDialogs.context. " +
                "Remove @Singleton or request it outside of test.Router.",
            DIALOGS + """
            @Singleton
            class Router(val dialogs: ThemedDialogs)

            @Composable
            fun Title() {
                val router: Router = inject()
            }
            """,
            composable = true
        )
        assertError(
            "test.ThemedDialogs needs the context of a screen, but the ViewModel test.Model keeps it. " +
                "Requested by Title.model -> Model.dialogs -> ThemedDialogs.context. " +
                "Request it in the screen and pass what the ViewModel needs to a function of it.",
            DIALOGS + """
            class Model(val dialogs: ThemedDialogs) : androidx.lifecycle.ViewModel()

            @Composable
            fun Title() {
                val model: Model = inject()
            }
            """,
            composable = true
        )
    }

    @Test
    fun `gives the activity of the screen`() {
        val result = build(
            """
            import androidx.activity.ComponentActivity
            import androidx.fragment.app.FragmentActivity

            class Gate(val activity: Activity, val component: ComponentActivity, val optional: Activity? = null)

            class Screen : FragmentActivity() {
                @Inject
                lateinit var gate: Gate
            }

            class Page : Fragment() {
                @Inject
                lateinit var host: FragmentActivity
            }

            class Label : android.view.View() {
                @Inject
                lateinit var host: Lazy<FragmentActivity>
            }
            """
        )

        assertEquals(
            """
            Gate.activity -> screenActivity() (com.ioc)
            Gate.component -> screenActivity() (com.ioc)
            Gate.optional -> screenActivity() (com.ioc)
            Label.host -> lazy screenActivity() (com.ioc)
            Page.host -> screenActivity() (com.ioc)
            Screen.gate -> Gate (test)
            """.trimIndent(),
            report(result, "report.txt")
        )
        val graph = report(result, "Graph.kt")
        val line = "fun screenActivity2(screen: Context): Activity = com.ioc.screenActivity(screen, Activity::class)"
        assertEquals(graph, true, graph.lines().contains(line))
    }

    @Test
    fun `lets a provider of the activity win`() {
        val result = build(
            """
            class Own : Activity()

            @Dependency
            fun own(): Activity {
                return Own()
            }

            @Singleton
            class Router(val activity: Activity)

            class Screen {
                @Inject
                lateinit var router: Router
            }
            """
        )

        assertEquals(
            "Router.activity -> own() (test)\nScreen.router -> Router (test)",
            report(result, "report.txt")
        )
    }

    @Test
    fun `does not let a singleton or a plain class keep or ask for the activity`() {
        assertError(
            "test.Gate needs the activity of a screen, but the @Singleton class test.Router keeps it. " +
                "Requested by Screen.router -> Router.gate -> Gate.activity. " +
                "Remove @Singleton or request it outside of test.Router.",
            """
            class Gate(val activity: Activity)

            @Singleton
            class Router(val gate: Gate)

            class Screen : Activity() {
                @Inject
                lateinit var router: Router
            }
            """
        )
        assertError(
            "test.Gate needs the activity of a screen, but test.Place is not an activity, a fragment or a View. " +
                "Requested by Place.gate -> Gate.activity. " +
                "Request it in an activity, a fragment, a View or with inject(). " +
                "In a test, add a @Dependency function or property that returns it.",
            """
            class Gate(val activity: Activity)

            class Place {
                @Inject
                lateinit var gate: Gate
            }
            """,
            test = true
        )
    }

    @Test
    fun `does not give an activity that the screen can never be`() {
        assertError(
            "test.Gate needs androidx.fragment.app.FragmentActivity, but test.Screen is not one. " +
                "Requested by Screen.gate -> Gate.activity. " +
                "Extend androidx.fragment.app.FragmentActivity or request android.app.Activity.",
            """
            class Gate(val activity: androidx.fragment.app.FragmentActivity)

            class Screen : androidx.activity.ComponentActivity() {
                @Inject
                lateinit var gate: Gate
            }
            """
        )
        assertError(
            "Page.host needs android.app.ListActivity, but the activity of the fragment test.Page " +
                "is androidx.fragment.app.FragmentActivity, never android.app.ListActivity. " +
                "Requested by Page.host. Request androidx.fragment.app.FragmentActivity or android.app.Activity.",
            """
            class Page : Fragment() {
                @Inject
                lateinit var host: android.app.ListActivity
            }
            """
        )
    }

    @Test
    fun `does not build an activity of the project`() {
        assertError(
            "Cannot build test.Home, it is created by Android. Requested by Screen.home. " +
                "Add a @Dependency function or property that returns test.Home.",
            """
            class Home : Activity()

            class Screen : Activity() {
                @Inject
                lateinit var home: Home
            }
            """
        )
    }

    @Test
    fun `lets a provider win over the screen`() {
        val result = build(
            DIALOGS + """
            class Own : android.content.ContextWrapper()

            @Dependency
            @ScreenContext
            fun own(): Context {
                return Own()
            }

            @Singleton
            class Router(val dialogs: ThemedDialogs)

            class Screen {
                @Inject
                lateinit var router: Router
            }
            """
        )

        assertEquals(
            """
            Router.dialogs -> ThemedDialogs (test)
            Screen.router -> Router (test)
            ThemedDialogs.context -> @ScreenContext own() (test)
            """.trimIndent(),
            report(result, "report.txt")
        )
    }

    @Test
    fun `leaves a screen field of a created fragment to the fragment`() {
        val result = build(
            DIALOGS + """
            class Page : Fragment() {
                @Inject
                lateinit var dialogs: ThemedDialogs
            }

            class Screen {
                @Inject
                lateinit var page: Page
            }
            """
        )

        val graph = report(result, "Graph.kt")

        assertEquals(graph, true, graph.lines().contains("fun page(): Page = Page()"))
    }

    @Test
    fun `gives a test class the fakes of the test sources`() {
        val result = build(
            DIALOGS + """
            class Own : Activity()

            @Dependency
            @ScreenContext
            fun context(): Context {
                return Own()
            }

            @Dependency
            fun activity(): Activity {
                return Own()
            }

            class Gate(val activity: Activity)

            class Check {
                @Inject
                lateinit var dialogs: ThemedDialogs

                @Inject
                lateinit var gate: Gate
            }
            """,
            test = true
        )

        assertEquals(
            """
            Check.dialogs -> ThemedDialogs (test)
            Check.gate -> Gate (test)
            Gate.activity -> activity() (test)
            ThemedDialogs.context -> @ScreenContext context() (test)
            """.trimIndent(),
            report(result, "report.txt")
        )
    }

    @Test
    fun `does not let a singleton class keep the context`() {
        assertError(
            "test.ThemedDialogs needs the context of a screen, but the @Singleton class test.Router keeps it. " +
                "Requested by Screen.presenter -> Presenter.router -> Router.dialogs -> ThemedDialogs.context. " +
                "Remove @Singleton or request it outside of test.Router.",
            DIALOGS + """
            @Singleton
            class Router(val dialogs: ThemedDialogs)

            class Presenter(val router: Router)

            class Screen : Activity() {
                @Inject
                lateinit var presenter: Presenter
            }
            """
        )
    }

    @Test
    fun `finds the path to the context around a cycle through Lazy`() {
        val cycle = DIALOGS + """
            class A(val b: B)

            class B(val a: Lazy<A>, val dialogs: ThemedDialogs)
            """
        assertError(
            "test.ThemedDialogs needs the context of a screen, but the @Singleton class test.Router keeps it. " +
                "Requested by Screen.router -> Router.a -> A.b -> B.dialogs -> ThemedDialogs.context. " +
                "Remove @Singleton or request it outside of test.Router.",
            cycle.trimIndent() + "\n" + """
            @Singleton
            class Router(val a: A)

            class Screen : Activity() {
                @Inject
                lateinit var router: Router
            }
            """.trimIndent()
        )
        assertError(
            "test.ThemedDialogs needs the context of a screen, but test.Place is not an activity, a fragment " +
                "or a View. Requested by Place.a -> A.b -> B.dialogs -> ThemedDialogs.context. " +
                "Request it in an activity, a fragment, a View or with inject().",
            cycle.trimIndent() + "\n" + """
            class Place {
                @Inject
                lateinit var a: A
            }
            """.trimIndent()
        )
    }

    @Test
    fun `needs compose ui in a module whose inject() needs a screen`() {
        val screen = """
            class Title

            @Composable
            fun Show() {
                val dialogs: ThemedDialogs = inject()
                val later: Lazy<ThemedDialogs> = inject()
                val title: Title = inject()
            }
            """
        val expected = listOf("dialogs", "later").map {
            "e: test.ThemedDialogs needs the context of a screen, but the module of Show.$it has no " +
                "androidx.compose.ui:ui to take it from. Requested by Show.$it -> ThemedDialogs.context. " +
                "Add androidx.compose.ui:ui to that module."
        }
        val imports = "package test\n\nimport android.content.Context\nimport com.ioc.ScreenContext\n" +
            "import androidx.compose.runtime.Composable\nimport com.ioc.inject"
        val own = compile(
            "$DIALOGS\n${screen.trimIndent()}",
            folder.newFolder(),
            library = android,
            compose = true,
            header = imports
        )
        assertEquals(own.messages, expected, own.messages.lines().filter { it.startsWith("e: ") })

        val library = compile(
            "$DIALOGS\n${screen.trimIndent()}",
            folder.newFolder(),
            graph = false,
            library = android,
            compose = true,
            header = imports
        )
        val app = compile("class App", folder.newFolder(), libraries = listOf(android, library))

        assertEquals(app.messages, expected, app.messages.lines().filter { it.startsWith("e: ") })
    }

    @Test
    fun `gives a host of another compilation what the app requests only further down`() {
        val app = build(
            """
            class Plain

            class Later

            class Holder(val dialogs: ThemedDialogs, val plain: Plain, val later: Lazy<Later>)

            class ThemedDialogs(@ScreenContext val context: Context)

            class Screen : Activity() {
                @Inject
                lateinit var holder: Holder
            }
            """
        )
        val host = compile(
            """
            class HostActivity : android.app.Activity() {
                @Inject
                lateinit var plain: Plain

                @Inject
                lateinit var dialogs: ThemedDialogs

                @Inject
                lateinit var later: Lazy<Later>
            }

            class HostFragment : androidx.fragment.app.Fragment() {
                @Inject
                lateinit var plain: Plain
            }

            class HostView : android.view.View() {
                @Inject
                lateinit var plain: Plain
            }
            """,
            folder.newFolder(),
            graph = false,
            libraries = listOf(android, app)
        )
        assertEquals(host.messages, KotlinCompilation.ExitCode.OK, host.exitCode)

        for (name in listOf("HostActivity", "HostFragment", "HostView")) {
            val instance = load(name, host, app, android).getDeclaredConstructor().newInstance()
            assertEquals("Plain", instance.read("plain").javaClass.simpleName)
        }
    }

    @Test
    fun `fills the fields of a generic base of an activity`() {
        val result = build(
            DIALOGS + """
            class Plain

            abstract class Base<T> : Activity() {
                @Inject
                lateinit var dialogs: ThemedDialogs

                @Inject
                lateinit var plain: Plain

                @Inject
                lateinit var later: Lazy<ThemedDialogs>
            }

            class Screen : Base<String>()
            """
        )

        assertEquals(
            """
            Base.dialogs -> ThemedDialogs (test)
            Base.later -> lazy ThemedDialogs (test)
            Base.plain -> Plain (test)
            ThemedDialogs.context -> @ScreenContext screenContext() (com.ioc)
            """.trimIndent(),
            report(result, "report.txt")
        )
        val screen = load("Screen", result, android).getDeclaredConstructor().newInstance()
        assertEquals("Plain", screen.read("plain").javaClass.simpleName)
    }

    @Test
    fun `does not let a singleton provider keep the context`() {
        assertError(
            "test.ThemedDialogs needs the context of a screen, but the @Singleton function test.router() keeps it. " +
                "Requested by Screen.router -> router.dialogs -> ThemedDialogs.context. " +
                "Remove @Singleton or request it outside of test.router().",
            DIALOGS + """
            class Router

            @Dependency
            @Singleton
            fun router(dialogs: ThemedDialogs): Router {
                return Router()
            }

            class Screen : Activity() {
                @Inject
                lateinit var router: Router
            }
            """
        )
    }

    @Test
    fun `sees the path through Lazy and a field of a singleton`() {
        assertError(
            "test.ThemedDialogs needs the context of a screen, but the @Singleton class test.Router keeps it. " +
                "Requested by Screen.router -> Router.dialogs -> ThemedDialogs.context. " +
                "Remove @Singleton or request it outside of test.Router.",
            DIALOGS + """
            @Singleton
            class Router(val dialogs: Lazy<ThemedDialogs>)

            class Screen : Activity() {
                @Inject
                lateinit var router: Router
            }
            """
        )
        assertError(
            "test.ThemedDialogs needs the context of a screen, but the @Singleton class test.Router keeps it. " +
                "Requested by Router.dialogs -> ThemedDialogs.context. " +
                "Remove @Singleton or request it outside of test.Router.",
            DIALOGS + """
            @Singleton
            class Router {
                @Inject
                lateinit var dialogs: ThemedDialogs
            }
            """
        )
    }

    @Test
    fun `does not let a ViewModel keep the context`() {
        assertError(
            "test.ThemedDialogs needs the context of a screen, but the ViewModel test.Model keeps it. " +
                "Requested by Screen.model -> Model.dialogs -> ThemedDialogs.context. " +
                "Request it in the screen and pass what the ViewModel needs to a function of it.",
            DIALOGS + """
            class Model(val dialogs: ThemedDialogs) : androidx.lifecycle.ViewModel()

            abstract class Screen : Activity(), androidx.lifecycle.ViewModelStoreOwner {
                @Inject
                lateinit var model: Model
            }
            """
        )
    }

    @Test
    fun `needs a screen at the start of the path`() {
        val places = mapOf(
            "class Place : Application()" to "test.Place",
            "class Place : android.app.Service()" to "test.Place",
            "class Place : android.content.BroadcastReceiver()" to "test.Place",
            "class Place : android.content.ContentProvider()" to "test.Place",
            "class Place" to "test.Place",
            "object Place" to "test.Place"
        )
        for ((declaration, owner) in places) {
            assertError(
                "test.ThemedDialogs needs the context of a screen, but $owner is not an activity, a fragment or a View. " +
                    "Requested by Place.presenter -> Presenter.dialogs -> ThemedDialogs.context. " +
                    "Request it in an activity, a fragment, a View or with inject().",
                DIALOGS + """
                class Presenter(val dialogs: ThemedDialogs)

                $declaration {
                    @Inject
                    lateinit var presenter: Presenter
                }
                """
            )
        }
    }

    @Test
    fun `does not fill a field of a class that the graph creates with the context`() {
        assertError(
            "test.ThemedDialogs needs the context of a screen, but test.Presenter is not an activity, a fragment or a View. " +
                "Requested by Presenter.dialogs -> ThemedDialogs.context. " +
                "Request it in an activity, a fragment, a View or with inject().",
            DIALOGS + """
            class Presenter {
                @Inject
                lateinit var dialogs: ThemedDialogs
            }

            class Screen : Activity() {
                @Inject
                lateinit var presenter: Presenter
            }
            """
        )
    }

    @Test
    fun `tells a test class how to get the context`() {
        assertError(
            "Check.context needs the context of a screen, but test.Check is not an activity, a fragment or a View. " +
                "Requested by Check.context. Request it in an activity, a fragment, a View or with inject(). " +
                "In a test, add a @Dependency @ScreenContext function or property that returns it.",
            """
            class Check {
                @Inject
                @ScreenContext
                lateinit var context: Context
            }
            """,
            test = true
        )
    }

    @Test
    fun `does not replace the context by a default value`() {
        assertError(
            "test.Holder needs the context of a screen, but test.Place is not an activity, a fragment or a View. " +
                "Requested by Place.holder -> Holder.context. Request it in an activity, a fragment, a View or with inject().",
            """
            class Holder(@ScreenContext val context: Context? = null)

            class Place {
                @Inject
                lateinit var holder: Holder
            }
            """
        )
    }

    @Test
    fun `takes another qualifier or a wrong type for an error`() {
        assertError(
            "@ScreenContext needs the type android.content.Context, not test.Theme. " +
                "Requested by Screen.theme.",
            """
            class Theme

            class Screen : Activity() {
                @Inject
                @ScreenContext
                lateinit var theme: Theme
            }
            """
        )
        assertError(
            "Several qualifiers on Holder.context: @Qualifier(\"other\"), @ScreenContext.",
            """
            class Holder(@ScreenContext @Qualifier("other") val context: Context)

            class Screen : Activity() {
                @Inject
                lateinit var holder: Holder
            }
            """
        )
    }
}
