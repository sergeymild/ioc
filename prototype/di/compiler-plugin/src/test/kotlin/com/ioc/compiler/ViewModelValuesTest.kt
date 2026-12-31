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

private const val HEADER = """import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.ioc.inject
import com.ioc.injectGenerated
import com.ioc.GeneratedInjectApi
import com.ioc.PassedArguments
"""

private const val HARNESS = """
class NoNodes : AbstractApplier<Unit>(Unit) {
    override fun insertTopDown(index: Int, instance: Unit) {}

    override fun insertBottomUp(index: Int, instance: Unit) {}

    override fun remove(index: Int, count: Int) {}

    override fun move(from: Int, to: Int, count: Int) {}

    override fun onClear() {}
}

class Owner : ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
}

fun composition(): Composition {
    return Composition(NoNodes(), Recomposer(kotlin.coroutines.EmptyCoroutineContext))
}
"""

private fun function(name: String, vararg parameters: String, model: String = "Model"): String {
    val names = parameters.map { it.substringBefore(':') }
    val listed = names.joinToString { "\"$it\"" }
    val declared = parameters.joinToString("") { "$it, " }
    val values = names.joinToString("") { "$it, " }
    return """
@OptIn(GeneratedInjectApi::class)
@Composable
@PassedArguments($listed)
fun $name(${declared}key: String? = null): $model {
    return injectGenerated<$model>(${values}key = key)
}
"""
}

class ViewModelValuesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun build(
        code: String,
        test: Boolean = false,
        library: JvmCompilationResult? = null,
        graph: Boolean = true,
        directory: File = folder.newFolder()
    ): JvmCompilationResult {
        return compile(HEADER + code.trimIndent() + HARNESS, directory, test, library, graph, compose = true)
    }

    private fun JvmCompilationResult.run(): List<Any?> {
        assertEquals(messages, KotlinCompilation.ExitCode.OK, exitCode)
        @Suppress("UNCHECKED_CAST")
        return classLoader.loadClass("test.TestKt").getMethod("run").invoke(null) as List<Any?>
    }

    private fun assertError(expected: String, code: String) {
        val result = build(code)

        assertEquals(result.messages, KotlinCompilation.ExitCode.COMPILATION_ERROR, result.exitCode)
        assertEquals(
            listOf(expected),
            result.messages.lines()
                .filter { it.startsWith("e: ") }
                .map { it.replace(Regex("^e: (file://\\S+ )?"), "") }
        )
    }

    private fun report(result: JvmCompilationResult, name: String): String {
        return File(result.outputDirectory.parentFile, name).readText()
    }

    @Test
    fun `passes values of every kind and supplies the rest`() {
        val result = build(
            """
            class Repo

            enum class Mode { ADD, EDIT }

            data class Filter(val query: String)

            open class Base

            class Sub : Base()

            class Model(
                val id: String,
                val count: Int,
                val missing: Long?,
                val mode: Mode,
                val filter: Filter,
                val names: List<CharSequence>,
                val done: (Int) -> String,
                val base: Base,
                val repo: Repo,
                val word: String = "default"
            ) : ViewModel()

            val seen = mutableListOf<Any?>()

            ${function(
                "injectModel",
                "id: String",
                "count: Int",
                "missing: Long?",
                "mode: Mode",
                "filter: Filter",
                "names: List<CharSequence>",
                "done: (Int) -> String",
                "base: Base"
            )}

            @Composable
            fun Screen(
                id: String,
                model: Model = injectModel(id, id.length, null, Mode.EDIT, Filter(id), listOf(id), { n -> id + n }, Sub())
            ) {
                val again = injectModel(id, 0, 1L, Mode.ADD, Filter(""), emptyList(), { _ -> "" }, Base())
                seen.add(model)
                seen.add(again)
            }

            fun run(): List<Any?> {
                val owner = Owner()
                val composition = composition()
                fun show(id: String, owner: Owner) {
                    composition.setContent {
                        CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                            Screen(id)
                        }
                    }
                }
                show("first", owner)
                show("second", owner)
                show("third", Owner())
                val model = seen.first() as Model
                return seen + listOf(
                    model.id,
                    model.count,
                    model.missing,
                    model.mode.name,
                    model.filter.query,
                    model.names,
                    model.done(1),
                    model.base.javaClass.simpleName,
                    model.word
                )
            }
            """
        )

        val values = result.run()

        assertEquals(values[0], values[1])
        assertEquals(values[0], values[2])
        assertEquals(values[0], values[3])
        assertEquals(false, values[0] == values[4])
        assertEquals(
            listOf("first", 5, null, "EDIT", "first", listOf("first"), "first1", "Sub", "default"),
            values.drop(6)
        )
        assertEquals(
            """
            Model.base -> value of the screen
            Model.count -> value of the screen
            Model.done -> value of the screen
            Model.filter -> value of the screen
            Model.id -> value of the screen
            Model.missing -> value of the screen
            Model.mode -> value of the screen
            Model.names -> value of the screen
            Model.repo -> Repo (test)
            Model.word -> default
            Screen.injectModel -> Model (test), ViewModel
            """.trimIndent(),
            report(result, "report.txt")
        )
    }

    @Test
    fun `shows the values in the readable graph`() {
        val result = build(
            """
            class Repo

            class Model(val id: String, val repo: Repo) : ViewModel()

            ${function("injectModel", "id: String")}

            ${function("injectWithRepo", "id: String", "repo: Repo")}

            @Composable
            fun Screen(id: String) {
                val model = injectModel(id)
                val values = injectWithRepo(inject<Repo>().toString(), Repo())
            }
            """
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        assertEquals(
            """
            // Model.repo, Screen.inject()
            fun repo(): Repo = Repo()

            // Screen.injectModel
            // ViewModel
            fun model(id: kotlin.String): Model = Model(id = id, repo = repo())

            // Screen.injectWithRepo
            // ViewModel
            fun model2(id: kotlin.String, repo: test.Repo): Model = Model(id = id, repo = repo)

            """.trimIndent(),
            report(result, "Graph.kt")
        )
    }

    @Test
    fun `passes the values to the parameters that the function names`() {
        val result = build(
            """
            class Repo

            class Model(
                val repo: Repo,
                val id: String,
                val word: String = "default",
                val page: Int,
                val other: Repo
            ) : ViewModel()

            val seen = mutableListOf<Any?>()

            ${function("injectModel", "id: String", "page: Int")}

            @Composable
            fun Screen() {
                val model = injectModel("first", 7)
                seen.add(model.id)
                seen.add(model.page)
                seen.add(model.word)
                seen.add(model.repo.javaClass.simpleName)
                seen.add(model.other.javaClass.simpleName)
            }

            fun run(): List<Any?> {
                composition().setContent {
                    CompositionLocalProvider(LocalViewModelStoreOwner provides Owner()) {
                        Screen()
                    }
                }
                return seen
            }
            """
        )

        assertEquals(listOf("first", 7, "default", "Repo", "Repo"), result.run())
        assertEquals(
            """
            Model.id -> value of the screen
            Model.other -> Repo (test)
            Model.page -> value of the screen
            Model.repo -> Repo (test)
            Model.word -> default
            Screen.injectModel -> Model (test), ViewModel
            """.trimIndent(),
            report(result, "report.txt")
        )
    }

    @Test
    fun `builds the ViewModel for a call from another module`() {
        val library = build(
            """
            class Repo

            class Model(val repo: Repo, val page: Int) : ViewModel()

            ${function("injectModel", "page: Int")}
            """,
            graph = false
        )
        assertEquals(library.messages, KotlinCompilation.ExitCode.OK, library.exitCode)
        val app = compile(
            """
            import androidx.compose.runtime.Composable

            @Composable
            fun Screen() {
                injectModel(7)
            }
            """,
            folder.newFolder("app"),
            name = "App.kt",
            library = library,
            compose = true
        )

        assertEquals(app.messages, KotlinCompilation.ExitCode.OK, app.exitCode)
        assertEquals(
            listOf(
                "Model.page -> value of the screen",
                "Model.repo -> Repo (test)",
                "Screen.injectModel -> Model (test), ViewModel"
            ),
            report(app, "report.txt").lines()
        )
    }

    @Test
    fun `asks the graph for nothing when the function is not called`() {
        val result = build(
            """
            interface Repo

            class Model(val id: String, val repo: Repo) : ViewModel()

            ${function("injectModel", "id: String")}
            """
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        assertEquals("", report(result, "report.txt"))
    }

    @Test
    fun `reports data that the function does not pass`() {
        assertError(
            "Model.filter is the data class test.Filter, the generated function cannot take it. " +
                "Requested by Screen.injectModel -> Model.filter. " +
                "It takes an enum, data or value class only from Kotlin sources of the project's modules " +
                "with the com.ioc.di plugin. Declare it there, or return it from a @Dependency function or property.",
            """
            data class Filter(val page: Int = 0)

            class Model(val id: String, val filter: Filter) : ViewModel()

            ${function("injectModel", "id: String")}

            @Composable
            fun Screen() {
                val model = injectModel("1")
            }
            """
        )
    }

    @Test
    fun `takes the values in a module without the graph`() {
        val library = build(
            """
            class Model(val id: Int, val name: String = "model") : ViewModel()

            ${function("injectModel", "id: Int")}

            @Composable
            fun Screen(): String {
                val model = injectModel(7)
                return "${'$'}{model.id} ${'$'}{model.name}"
            }
            """,
            graph = false
        )
        assertEquals(library.messages, KotlinCompilation.ExitCode.OK, library.exitCode)
        val app = compile(
            """
            import androidx.compose.runtime.Composable

            class App
            """,
            folder.newFolder("app"),
            library = library
        )
        assertEquals(app.messages, KotlinCompilation.ExitCode.OK, app.exitCode)
        assertEquals(
            listOf(
                "Model.id -> value of the screen",
                "Model.name -> default",
                "Screen.injectModel -> Model (test), ViewModel"
            ),
            report(app, "report.txt").lines()
        )
    }

    @Test
    fun `keeps the fakes of a test for the other parameters`() {
        val result = build(
            """
            interface Repo {
                fun name(): String
            }

            class FakeRepo : Repo {
                override fun name(): String {
                    return "fake"
                }
            }

            class Model(val id: String, val repo: Repo) : ViewModel()

            ${function("injectModel", "id: String")}

            var seen = ""

            @Composable
            fun Screen(model: Model = injectModel("1")) {
                seen = model.id + " " + model.repo.name()
            }

            fun run(): List<Any?> {
                composition().setContent {
                    CompositionLocalProvider(LocalViewModelStoreOwner provides Owner()) {
                        Screen()
                    }
                }
                return listOf(seen)
            }
            """,
            test = true
        )

        assertEquals(listOf("1 fake"), result.run())
    }

    @Test
    fun `says to pass a missing value to the generated function`() {
        assertError(
            "Cannot build kotlin.String. Requested by Screen.model -> Model.id. Pass the value to injectModel(...).",
            """
            class Model(val id: String) : ViewModel()

            ${function("injectModel", "id: String")}

            @Composable
            fun Screen() {
                val model: Model = inject()
            }
            """
        )
    }

    @Test
    fun `says to pass a missing enum to the generated function`() {
        assertError(
            "No implementation of test.Mode. Requested by Screen.model -> Model.mode. " +
                "Add a class that implements it in a module with the com.ioc.di plugin. " +
                "Or pass the value to injectModel(...).",
            """
            enum class Mode { ADD }

            class Model(val mode: Mode) : ViewModel()

            ${function("injectModel", "mode: Mode")}

            @Composable
            fun Screen() {
                val model: Model = inject()
            }
            """
        )
    }

    @Test
    fun `says who passes a value of the screen when there is no function`() {
        assertError(
            "Cannot build kotlin.String. Requested by Screen.model -> Model.id. " +
                "No injectModel(...) passes it. The function is generated if the module of test.Model uses " +
                "Compose, for a Kotlin primitive, String, collection, range, Duration or function, and for an enum, data or value " +
                "class of a module of the project with the com.ioc.di plugin.",
            """
            class Model(val id: String) : ViewModel()

            @Composable
            fun Screen() {
                val model: Model = inject()
            }
            """
        )
    }

    @Test
    fun `reports a fake that does not take the values`() {
        val library = compile(
            """
            open class Model(val id: String) : ViewModel()

            ${function("injectModel", "id: String")}
            """,
            folder.newFolder("library"),
            graph = false,
            name = "Library.kt",
            header = "package library\n\nimport androidx.compose.runtime.Composable\n" +
                "import androidx.lifecycle.ViewModel\nimport com.ioc.GeneratedInjectApi\n" +
                "import com.ioc.PassedArguments\nimport com.ioc.injectGenerated",
            compose = true
        )
        assertEquals(library.messages, KotlinCompilation.ExitCode.OK, library.exitCode)

        val result = build(
            """
            class FakeModel : library.Model("fake")

            @Composable
            fun Screen() {
                val model = library.injectModel("1")
            }
            """,
            test = true,
            library = library
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.COMPILATION_ERROR, result.exitCode)
        assertEquals(
            listOf(
                "e: test.FakeModel replaces library.Model and does not take the values of injectModel(). " +
                    "Requested by Screen.injectModel. Give it the same parameters: id."
            ),
            result.messages.lines().filter { it.startsWith("e: ") }
        )
    }

    @Test
    fun `reports a qualified parameter that the function passes`() {
        assertError(
            "Model.id has the qualifier @Address, the generated function cannot pass it. " +
                "Requested by Screen.injectModel. Declare the qualifier in a Kotlin file of a module of the project " +
                "that has the com.ioc.di plugin, so that the function leaves the parameter to the graph.",
            """
            @Qualifier
            annotation class Address

            class Model(@Address val id: String) : ViewModel()

            ${function("injectModel", "id: String")}

            @Composable
            fun Screen() {
                val model = injectModel("1")
            }
            """
        )
    }

    @Test
    fun `reports a value of the screen that a provider returns too`() {
        assertError(
            "Model.title is passed by injectModel(), but test.title returns test.Title too. " +
                "Requested by Screen.injectModel. Write the return type of the @Dependency in a module " +
                "that the module of test.Model depends on, or give it a qualifier.",
            """
            data class Title(val text: String)

            @Dependency
            fun title() = Title("graph")

            class Model(val title: Title) : ViewModel()

            ${function("injectModel", "title: Title")}

            @Composable
            fun Screen() {
                val model = injectModel(Title("screen"))
            }
            """
        )
    }

    @Test
    fun `keeps the default of data that the function does not pass`() {
        val result = build(
            """
            data class Filter(val page: Int = 0)

            class Model(val id: String, val filter: Filter = Filter(7)) : ViewModel()

            ${function("injectModel", "id: String")}

            var seen = 0

            @Composable
            fun Screen() {
                seen = injectModel("1").filter.page
            }

            fun run(): List<Any?> {
                composition().setContent {
                    CompositionLocalProvider(LocalViewModelStoreOwner provides Owner()) {
                        Screen()
                    }
                }
                return listOf(seen)
            }
            """
        )

        assertEquals(listOf(7), result.run())
    }

    @Test
    fun `reports a name that no parameter has`() {
        assertError(
            "injectModel() passes id, but test.Model has no constructor parameter with this name. " +
                "Requested by Screen.injectModel. Build the project again.",
            """
            class Model : ViewModel()

            ${function("injectModel", "id: String")}

            @Composable
            fun Screen() {
                val model = injectModel("1")
            }
            """
        )
    }

    @Test
    fun `does not index a file for the generated body alone`() {
        val directory = folder.newFolder()
        val result = compile(
            """
            class Model(val id: String) : ViewModel()

            ${function("injectModel", "id: String")}
            """,
            directory,
            graph = false,
            header = "package test\n\nimport androidx.compose.runtime.Composable\n" +
                "import androidx.lifecycle.ViewModel\nimport com.ioc.GeneratedInjectApi\n" +
                "import com.ioc.PassedArguments\nimport com.ioc.injectGenerated",
            compose = true
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        val indexed = File(result.outputDirectory, "ioc/index").listFiles().orEmpty()
        assertEquals(emptyList<String>(), indexed.map { it.name }.filter { it.startsWith("E_") })
    }

    @Test
    fun `explains a call from a module without the plugin`() {
        val library = build(
            """
            class Model(val id: String) : ViewModel()

            ${function("injectModel", "id: String")}
            """
        )
        assertEquals(library.messages, KotlinCompilation.ExitCode.OK, library.exitCode)
        val app = compile(
            """
            import androidx.compose.runtime.Composable

            fun run(): List<Any?> {
                var message: String? = null
                try {
                    composition().setContent {
                        CompositionLocalProvider(LocalViewModelStoreOwner provides Owner()) {
                            injectModel("1")
                        }
                    }
                } catch (error: IllegalStateException) {
                    message = error.message
                }
                return listOf(message)
            }
            """,
            folder.newFolder("app"),
            name = "App.kt",
            library = library,
            graph = false,
            header = "package test\n\nimport androidx.compose.runtime.CompositionLocalProvider\n" +
                "import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner",
            compose = true,
            plugin = false
        )

        assertEquals(
            listOf(
                "Cannot build test.Model, the graph has no code for it. Requested by injectModel.inject(). " +
                    "The module that calls the generated function needs the com.ioc.di plugin."
            ),
            app.classLoader.loadClass("test.AppKt").getMethod("run").invoke(null)
        )
    }

    @Test
    fun `keeps the default of a data class with inject unless a provider gives it`() {
        val result = build(
            """
            data class Filter(val page: Int = 0)

            enum class Tab { INFO, ORDERS }

            data class Title(val text: String)

            @Dependency
            fun title() = Title("graph")

            class Model(
                val filter: Filter = Filter(7),
                val tab: Tab = Tab.ORDERS,
                val title: Title = Title("default")
            ) : ViewModel()

            var seen = emptyList<Any>()

            @Composable
            fun Screen() {
                val model: Model = inject()
                seen = listOf(model.filter.page, model.tab.name, model.title.text)
            }

            fun run(): List<Any?> {
                composition().setContent {
                    CompositionLocalProvider(LocalViewModelStoreOwner provides Owner()) {
                        Screen()
                    }
                }
                return seen
            }
            """
        )

        assertEquals(listOf(7, "ORDERS", "graph"), result.run())
    }

    @Test
    fun `reports a function that takes another type than the constructor`() {
        assertError(
            "injectModel() takes test.Other for mode, but test.Model takes test.Mode. " +
                "Requested by Screen.injectModel. Write the type with its full name in the constructor.",
            """
            enum class Mode { A }

            enum class Other { A }

            class Model(val mode: Mode) : ViewModel()

            ${function("injectModel", "mode: Other")}

            @Composable
            fun Screen() {
                val model = injectModel(Other.A)
            }
            """
        )
    }
}
