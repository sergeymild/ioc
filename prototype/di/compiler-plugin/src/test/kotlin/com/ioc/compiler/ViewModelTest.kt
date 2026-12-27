@file:OptIn(ExperimentalCompilerApi::class)

package com.ioc.compiler

import com.tschuchort.compiletesting.JvmCompilationResult
import com.tschuchort.compiletesting.KotlinCompilation
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.net.URLClassLoader

private const val IMPORTS = """import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.SAVED_STATE_REGISTRY_OWNER_KEY
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.VIEW_MODEL_STORE_OWNER_KEY
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.enableSavedStateHandles
"""

private const val OWNER = """
abstract class Owner : ViewModelStoreOwner {
    override var viewModelStore = ViewModelStore()
}
"""

private const val SAVED_STATE_OWNER = """
class Screen :
    ViewModelStoreOwner,
    androidx.savedstate.SavedStateRegistryOwner,
    HasDefaultViewModelProviderFactory {
    override val viewModelStore = ViewModelStore()

    override val lifecycle: androidx.lifecycle.Lifecycle = androidx.lifecycle.LifecycleRegistry.createUnsafe(this)

    private val controller = androidx.savedstate.SavedStateRegistryController.create(this)

    override val savedStateRegistry: androidx.savedstate.SavedStateRegistry
        get() = controller.savedStateRegistry

    override val defaultViewModelProviderFactory: androidx.lifecycle.ViewModelProvider.Factory
        get() = error("unused")

    override val defaultViewModelCreationExtras: androidx.lifecycle.viewmodel.CreationExtras
        get() {
            val extras = androidx.lifecycle.viewmodel.MutableCreationExtras()
            extras[SAVED_STATE_REGISTRY_OWNER_KEY] = this
            extras[VIEW_MODEL_STORE_OWNER_KEY] = this
            val arguments = androidx.savedstate.savedState(mapOf("id" to "42"))
            extras[androidx.lifecycle.DEFAULT_ARGS_KEY] = arguments
            return extras
        }

    init {
        controller.performRestore(null)
        enableSavedStateHandles()
    }

    @Inject
    lateinit var model: Model
}
"""

class ViewModelTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun build(
        code: String,
        test: Boolean = false,
        directory: File = folder.root,
        library: JvmCompilationResult? = null,
        graph: Boolean = true
    ): JvmCompilationResult {
        return compile(IMPORTS + code.trimIndent(), directory, test, library, graph)
    }

    private fun assertError(expected: String, code: String, test: Boolean = false) {
        val result = build(code, test)

        assertEquals(result.messages, KotlinCompilation.ExitCode.COMPILATION_ERROR, result.exitCode)
        assertTrue(result.messages, result.messages.contains(expected))
    }

    private fun Any.call(name: String): Any? {
        return javaClass.getMethod(name).invoke(this)
    }

    private fun load(name: String, vararg modules: JvmCompilationResult): Any {
        val classes = modules.map { it.outputDirectory.toURI().toURL() }
        return URLClassLoader(classes.toTypedArray(), javaClass.classLoader)
            .loadClass(name)
            .getDeclaredConstructor()
            .newInstance()
    }

    @Test
    fun `fills the field on the first access`() {
        val result = build(
            OWNER + """
            object Counter {
                @JvmField
                var created = 0
            }

            class Model : ViewModel() {
                init {
                    Counter.created++
                }
            }

            class Screen : Owner() {
                @Inject
                lateinit var model: Model
            }
            """
        )

        val screen = result.create("Screen")
        val counter = result.classLoader.loadClass("test.Counter").getField("created")
        assertEquals(0, counter.get(null))

        assertSame(screen.read("model"), screen.read("model"))
        assertEquals(1, counter.get(null))
    }

    @Test
    fun `keeps one instance per store and clears it with the store`() {
        val result = build(
            OWNER + """
            class Model : ViewModel() {
                var cleared = false

                override fun onCleared() {
                    cleared = true
                }
            }

            class Screen : Owner() {
                @Inject
                lateinit var first: Model

                @Inject
                lateinit var second: Model

                fun recreated(): Screen {
                    val screen = Screen()
                    screen.viewModelStore = viewModelStore
                    return screen
                }

                fun close() {
                    viewModelStore.clear()
                }
            }
            """
        )

        val screen = result.create("Screen")
        val model = screen.read("first")

        assertSame(model, screen.read("second"))
        assertSame(model, checkNotNull(screen.call("recreated")).read("first"))
        assertNotSame(model, result.create("Screen").read("first"))
        screen.call("close")
        assertEquals(true, model.read("cleared"))
    }

    @Test
    fun `resolves the constructor like any other class`() {
        val result = build(
            OWNER + """
            interface Repo

            class OnlineRepo : Repo

            @Qualifier("offline")
            class OfflineRepo : Repo

            @Singleton
            class Database

            class Model(
                val repo: Repo,
                @Qualifier("offline") val offline: Repo,
                val database: Database
            ) : ViewModel()

            class Screen : Owner() {
                @Inject
                lateinit var model: Model

                @Inject
                lateinit var database: Database
            }
            """
        )

        val screen = result.create("Screen")
        val model = screen.read("model")

        assertEquals("test.OnlineRepo", model.read("repo").javaClass.name)
        assertEquals("test.OfflineRepo", model.read("offline").javaClass.name)
        assertSame(screen.read("database"), model.read("database"))
    }

    @Test
    fun `builds the saved state handle from the extras of the owner`() {
        val result = build(
            """
            class Model(val state: SavedStateHandle) : ViewModel() {
                val id: String
                    get() = checkNotNull(state.get<String>("id"))
            }
            """ + SAVED_STATE_OWNER
        )

        assertEquals("42", result.create("Screen").read("model").read("id"))
    }

    @Test
    fun `builds view models of a library module in the graph module`() {
        val library = build(
            OWNER + """
            class Url

            class Model(val url: Url) : ViewModel()

            class Screen : Owner() {
                @Inject
                lateinit var model: Model
            }
            """,
            directory = folder.newFolder("library"),
            graph = false
        )
        assertEquals(library.messages, KotlinCompilation.ExitCode.OK, library.exitCode)

        val app = compile("class App", folder.newFolder("app"), library = library)

        assertEquals(app.messages, KotlinCompilation.ExitCode.OK, app.exitCode)
        val screen = load("test.Screen", app, library)
        assertEquals("test.Url", screen.read("model").read("url").javaClass.name)
    }

    @Test
    fun `reads and sets the property like a lateinit one`() {
        val result = build(
            OWNER + """
            class Model : ViewModel()

            class Screen : Owner() {
                @Inject
                private lateinit var model: Model

                fun initialized(): Boolean {
                    return ::model.isInitialized
                }

                fun nested(): Boolean {
                    val check = { ::model.isInitialized }
                    return check()
                }

                fun read(): Model {
                    return model
                }

                fun set(value: Model): Model {
                    model = value
                    return model
                }
            }

            class Other : Owner() {
                @Inject
                lateinit var model: Model

                fun set(): Boolean {
                    val value = Model()
                    model = value
                    return model === value
                }
            }
            """
        )

        val screen = result.create("Screen")

        assertEquals(false, screen.call("initialized"))
        assertEquals(false, screen.call("nested"))
        val model = screen.call("read")
        assertEquals(true, screen.call("initialized"))
        assertEquals(true, screen.call("nested"))
        assertSame(model, screen.call("read"))
        assertEquals(true, result.create("Other").call("set"))
    }

    @Test
    fun `reads a private property from an inner class and a companion`() {
        val result = build(
            OWNER + """
            class Model : ViewModel()

            class Screen : Owner() {
                @Inject
                private lateinit var model: Model

                inner class Inner {
                    fun initialized(): Boolean {
                        return ::model.isInitialized
                    }

                    fun read(): Model {
                        return model
                    }
                }

                companion object {
                    fun initialized(screen: Screen): Boolean {
                        return screen::model.isInitialized
                    }

                    fun read(screen: Screen): Model {
                        return screen.model
                    }
                }

                fun inner(): List<Any> {
                    val inner = Inner()
                    return listOf(inner.initialized(), inner.read(), inner.initialized())
                }

                fun companion(): List<Any> {
                    return listOf(initialized(this), read(this), initialized(this))
                }
            }
            """
        )

        for (access in listOf("inner", "companion")) {
            val (before, model, after) = result.create("Screen").call(access) as List<*>

            assertEquals(false, before)
            assertEquals("test.Model", checkNotNull(model).javaClass.name)
            assertEquals(true, after)
        }
    }

    @Test
    fun `fills protected and overridden properties`() {
        val result = build(
            OWNER + """
            class Model : ViewModel()

            open class Base : Owner() {
                @Inject
                protected lateinit var hidden: Model

                @Inject
                open lateinit var model: Model

                fun base(): Model {
                    return model
                }
            }

            class Screen : Base() {
                @Inject
                override lateinit var model: Model

                fun child(): Model {
                    return hidden
                }
            }
            """
        )

        val screen = result.create("Screen")
        val model = screen.call("base")

        assertEquals("test.Model", checkNotNull(model).javaClass.name)
        assertSame(model, screen.read("model"))
        assertSame(model, screen.call("child"))
    }

    @Test
    fun `shares a view model between its abstract type and its class`() {
        val result = build(
            OWNER + """
            abstract class Presenter : ViewModel()

            class Model : Presenter()

            class Screen : Owner() {
                @Inject
                lateinit var presenter: Presenter

                @Inject
                lateinit var model: Model
            }
            """
        )

        val screen = result.create("Screen")

        assertSame(screen.read("presenter"), screen.read("model"))
    }

    @Test
    fun `fills a property of a base screen from another module`() {
        val library = build(
            OWNER + """
            class Model : ViewModel()

            open class BaseScreen : Owner() {
                @Inject
                lateinit var model: Model
            }
            """,
            directory = folder.newFolder("library"),
            graph = false
        )
        assertEquals(library.messages, KotlinCompilation.ExitCode.OK, library.exitCode)

        val app = compile("class Screen : BaseScreen()", folder.newFolder("app"), library = library, name = "App.kt")

        assertEquals(app.messages, KotlinCompilation.ExitCode.OK, app.exitCode)
        val screen = load("test.Screen", app, library)
        assertEquals("test.Model", screen.read("model").javaClass.name)
        assertSame(screen.read("model"), screen.read("model"))
    }

    @Test
    fun `refuses a view model in a main class that is not an owner`() {
        val expected = "Cannot inject the ViewModel test.Model into Screen.model: " +
            "test.Screen is not a ViewModelStoreOwner, such as ComponentActivity."
        val code = """
            class Model : ViewModel()

            class Screen {
                @Inject
                lateinit var model: Model
            }
        """

        assertError(expected, code)
        val library = build(code, directory = folder.newFolder("library"), graph = false)
        assertTrue(library.messages, library.messages.contains(expected))
    }

    @Test
    fun `builds a view model directly in a test class`() {
        val result = build(
            """
            interface Repo

            class FakeRepo : Repo

            class Model(val repo: Repo, val state: SavedStateHandle) : ViewModel() {
                val keys: Int
                    get() = state.keys().size
            }

            class ModelTest {
                @Inject
                lateinit var model: Model

                @Inject
                lateinit var other: Model
            }
            """,
            test = true
        )

        val test = result.create("ModelTest")
        val model = test.read("model")

        assertEquals("test.FakeRepo", model.read("repo").javaClass.name)
        assertEquals(0, model.read("keys"))
        assertSame(model, test.read("model"))
        assertNotSame(model, test.read("other"))
    }

    @Test
    fun `throws for a missing implementation of a view model when it is read in a test`() {
        val result = build(
            """
            interface Repo

            class Model(val repo: Repo) : ViewModel()

            class ModelTest {
                @Inject
                lateinit var model: Model
            }
            """,
            test = true
        )
        val test = result.create("ModelTest")

        val failure = assertThrows(InvocationTargetException::class.java) {
            test.read("model")
        }

        assertEquals(
            "No implementation of test.Repo. Requested by Model.repo. Add a class that implements it in a module with the com.ioc.di plugin.",
            failure.cause?.message
        )
    }

    @Test
    fun `reports a missing implementation with the chain through the view model`() {
        assertError(
            "No implementation of test.Repo. Requested by Screen.model -> Model.repo. " +
                "Add a class that implements it in a module with the com.ioc.di plugin.",
            OWNER + """
            interface Repo

            class Model(val repo: Repo) : ViewModel()

            class Screen : Owner() {
                @Inject
                lateinit var model: Model
            }
            """
        )
    }

    @Test
    fun `refuses a saved state handle in a parameter of an ordinary class`() {
        assertError(
            "SavedStateHandle is only available in a ViewModel constructor. " +
                "Requested by Screen.service -> Service.state.",
            """
            class Service(val state: SavedStateHandle)

            class Screen {
                @Inject
                lateinit var service: Service
            }
            """
        )
    }

    @Test
    fun `refuses a saved state handle in a field`() {
        assertError(
            "SavedStateHandle is only available in a ViewModel constructor. Requested by Screen.state.",
            OWNER + """
            class Screen : Owner() {
                @Inject
                lateinit var state: SavedStateHandle
            }
            """
        )
    }

    @Test
    fun `refuses a view model in a parameter of an ordinary class`() {
        assertError(
            "A ViewModel cannot be a constructor parameter: test.Model. " +
                "Requested by Screen.service -> Service.model. " +
                "Inject it into a field of a ViewModelStoreOwner or a View.",
            """
            class Model : ViewModel()

            class Service(val model: Model)

            class Screen {
                @Inject
                lateinit var service: Service
            }
            """
        )
    }

    @Test
    fun `refuses a view model in a parameter of a singleton that is also injected in a field`() {
        assertError(
            "A ViewModel cannot be a constructor parameter: test.Model. " +
                "Requested by Screen.service -> Service.model. " +
                "Inject it into a field of a ViewModelStoreOwner or a View.",
            OWNER + """
            class Model : ViewModel()

            @Singleton
            class Service(val model: Model)

            class Screen : Owner() {
                @Inject
                lateinit var model: Model

                @Inject
                lateinit var service: Service
            }
            """
        )
    }

    @Test
    fun `refuses a view model in a parameter of another view model in tests too`() {
        assertError(
            "A ViewModel cannot be a constructor parameter: test.Model. " +
                "Requested by Screen.other -> Other.model. " +
                "Inject it into a field of a ViewModelStoreOwner or a View.",
            OWNER + """
            class Model : ViewModel()

            class Other(val model: Model) : ViewModel()

            class Screen : Owner() {
                @Inject
                lateinit var other: Other
            }
            """,
            true
        )
    }

    @Test
    fun `refuses a view model in a field of another view model`() {
        assertError(
            "Cannot inject the ViewModel test.Model into Other.model: " +
                "test.Other is not a ViewModelStoreOwner, such as ComponentActivity.",
            """
            class Model : ViewModel()

            class Other : ViewModel() {
                @Inject
                lateinit var model: Model
            }
            """
        )
    }

    @Test
    fun `refuses a view model in a field of a constructed class in tests`() {
        assertError(
            "A ViewModel needs a ViewModelStoreOwner: test.Model. " +
                "Requested by Screen.service -> Service.model.",
            """
            class Model : ViewModel()

            class Service {
                @Inject
                lateinit var model: Model
            }

            class Screen {
                @Inject
                lateinit var service: Service
            }
            """,
            true
        )
    }

    @Test
    fun `refuses a singleton view model`() {
        assertError(
            "@Singleton is not allowed on the ViewModel test.Model, it lives as long as its screen.",
            """
            @Singleton
            class Model : ViewModel()
            """
        )
    }

    @Test
    fun `reports a requested singleton view model with a saved state handle without crashing`() {
        assertError(
            "@Singleton is not allowed on the ViewModel test.Model, it lives as long as its screen.",
            OWNER + """
            @Singleton
            class Model(val state: SavedStateHandle) : ViewModel()

            class Screen : Owner() {
                @Inject
                lateinit var model: Model
            }
            """
        )
    }

    @Test
    fun `refuses a view model behind an interface`() {
        assertError(
            "test.Presenter is implemented by the ViewModel test.Model. Requested by Screen.presenter. " +
                "Inject the ViewModel by its class.",
            OWNER + """
            interface Presenter

            class Model : ViewModel(), Presenter

            class Screen : Owner() {
                @Inject
                lateinit var presenter: Presenter
            }
            """
        )
    }

    @Test
    fun `marks view models in the report and the readable graph`() {
        val result = build(
            OWNER + """
            class Url

            class Model(val url: Url, val state: SavedStateHandle) : ViewModel()

            class Screen : Owner() {
                @Inject
                lateinit var model: Model
            }
            """
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        assertEquals(
            """
            Model.state -> SavedStateHandle of the screen
            Model.url -> Url (test)
            Screen.model -> Model (test), ViewModel
            """.trimIndent(),
            File(folder.root, "report.txt").readText()
        )
        val graph = File(folder.root, "Graph.kt").readText()
        assertTrue(
            graph,
            graph.contains(
                "// Screen.model\n// ViewModel\n" +
                    "fun model(savedStateHandle: SavedStateHandle): Model = " +
                    "Model(url = url(), state = savedStateHandle)"
            )
        )
        assertFalse(graph, graph.contains("fun savedStateHandle"))
        assertEquals("3 injections, 2 objects", File(folder.root, "summary.txt").readText())
    }

    @Test
    fun `creates nothing behind a Lazy constructor parameter of a view model`() {
        val result = build(
            OWNER + """
            object Counter {
                @JvmField
                var created = 0
            }

            class Database {
                init {
                    Counter.created++
                }
            }

            class Model(val database: Lazy<Database>) : ViewModel()

            class Screen : Owner() {
                @Inject
                lateinit var model: Model
            }
            """
        )

        val model = checkNotNull(result.create("Screen").read("model"))
        val counter = result.classLoader.loadClass("test.Counter").getField("created")
        assertEquals(0, counter.get(null))

        val database = model.read("database") as Lazy<*>
        assertSame(database.value, database.value)
        assertEquals(1, counter.get(null))
    }

    @Test
    fun `refuses a Lazy view model`() {
        assertError(
            "Lazy<T> does not support the ViewModel test.Model. " +
                "Requested by Screen.model. A ViewModel field is already filled on first access.",
            OWNER + """
            class Model : ViewModel()

            class Screen : Owner() {
                @Inject
                lateinit var model: Lazy<Model>
            }
            """
        )
    }

    @Test
    fun `refuses a Lazy saved state handle`() {
        assertError(
            "Lazy<T> does not support SavedStateHandle. Requested by Screen.model -> Model.state. " +
                "Take it in a ViewModel constructor.",
            OWNER + """
            class Model(val state: Lazy<SavedStateHandle>) : ViewModel()

            class Screen : Owner() {
                @Inject
                lateinit var model: Model
            }
            """
        )
    }

    @Test
    fun `refuses a Lazy of an abstract view model in the app and in tests`() {
        for (test in listOf(false, true)) {
            val result = build(
                OWNER + """
                abstract class Model : ViewModel()

                class Screen : Owner() {
                    @Inject
                    lateinit var model: Lazy<Model>
                }
                """,
                test,
                folder.newFolder("test-$test")
            )

            assertEquals(
                result.messages,
                listOf(
                    "e: Lazy<T> does not support the ViewModel test.Model. Requested by Screen.model. " +
                        "A ViewModel field is already filled on first access."
                ),
                result.messages.lines().filter { it.startsWith("e: ") }
            )
        }
    }
}
