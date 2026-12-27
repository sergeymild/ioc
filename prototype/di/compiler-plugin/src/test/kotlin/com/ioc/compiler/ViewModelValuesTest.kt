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
    fun `passes the values to the first parameters and supplies the rest`() {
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

            @Composable
            fun Screen(id: String, model: Model = inject(id, id.length, null, Mode.EDIT, Filter(id), listOf(id), { n: Int -> id + n }, Sub())) {
                val again: Model = inject(id, 0, 1L, Mode.ADD, Filter(""), emptyList<String>(), { _: Int -> "" }, Base())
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
            Model.base -> value of inject()
            Model.count -> value of inject()
            Model.done -> value of inject()
            Model.filter -> value of inject()
            Model.id -> value of inject()
            Model.missing -> value of inject()
            Model.mode -> value of inject()
            Model.names -> value of inject()
            Model.repo -> Repo (test)
            Model.word -> default
            Screen.again -> Model (test), ViewModel
            Screen.model -> Model (test), ViewModel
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

            @Composable
            fun Screen(id: String) {
                val model: Model = inject(id)
                val values: Model = inject(inject<Repo>().toString(), Repo())
            }
            """
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        assertEquals(
            """
            // Model.repo, Screen.inject()
            fun repo(): Repo = Repo()

            // Screen.model
            // ViewModel
            fun model(id: kotlin.String): Model = Model(id = id, repo = repo())

            // Screen.values
            // ViewModel
            fun model2(id: kotlin.String, repo: test.Repo): Model = Model(id = id, repo = repo)

            """.trimIndent(),
            report(result, "Graph.kt")
        )
    }

    @Test
    fun `takes the values in a module without the graph`() {
        val library = build(
            """
            class Model(val id: Int, val name: String = "model") : ViewModel()

            @Composable
            fun Screen(): String {
                val model: Model = inject(7)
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
            listOf("Model.id -> value of inject()", "Model.name -> default", "Screen.model -> Model (test), ViewModel"),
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

            var seen = ""

            @Composable
            fun Screen(model: Model = inject("1")) {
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
    fun `takes the collections of Java`() {
        val result = build(
            """
            class Lines(val lines: List<String>) : ViewModel()

            class Variables(val variables: Map<String, String>) : ViewModel()

            val seen = mutableListOf<Any>()

            fun run(): List<Any?> {
                composition().setContent {
                    CompositionLocalProvider(LocalViewModelStoreOwner provides Owner()) {
                        val single: Lines = inject(java.util.Collections.singletonList(System.lineSeparator()))
                        val variables: Variables = inject(System.getenv())
                        seen.add(single.lines.single())
                        seen.add(variables.variables.size)
                    }
                }
                composition().setContent {
                    CompositionLocalProvider(LocalViewModelStoreOwner provides Owner()) {
                        val built: Lines = inject(listOf(System.lineSeparator()))
                        seen.add(built.lines.single())
                    }
                }
                return seen
            }
            """
        )

        assertEquals(listOf(System.lineSeparator(), System.getenv().size, System.lineSeparator()), result.run())
    }

    @Test
    fun `takes a Java array and reads the inner types of Java both ways`() {
        val result = build(
            """
            class Names(val names: Array<String>) : ViewModel()

            class Parts(val parts: Array<String>) : ViewModel()

            class Lines(val lines: MutableList<String?>) : ViewModel()

            class Strict(val lines: MutableList<String>) : ViewModel()

            val seen = mutableListOf<Any?>()

            fun run(): List<Any?> {
                composition().setContent {
                    CompositionLocalProvider(LocalViewModelStoreOwner provides Owner()) {
                        val files = java.io.File(".").list()
                        val names: Names = inject(files)
                        val array: Parts = inject(java.util.regex.Pattern.compile(",").split("a,b"))
                        val lines: Lines = inject(java.util.Collections.singletonList(System.lineSeparator()))
                        seen.add(names.names === files)
                        seen.add(array.parts.size)
                        seen.add(lines.lines.single())
                    }
                }
                composition().setContent {
                    CompositionLocalProvider(LocalViewModelStoreOwner provides Owner()) {
                        val strict: Strict = inject(java.util.Collections.singletonList("x"))
                        seen.add(strict.lines.single())
                    }
                }
                return seen
            }
            """
        )

        assertEquals(listOf(true, 2, System.lineSeparator(), "x"), result.run())
    }

    @Test
    fun `names a Java type without its platform marks`() {
        assertError(
            "inject() passes kotlin.collections.MutableList<kotlin.String> to test.Model.ids, " +
                "which takes kotlin.collections.List<kotlin.Int>. Requested by Screen.model. " +
                "Pass a value of the type kotlin.collections.List<kotlin.Int>.",
            """
            class Model(val ids: List<Int>) : ViewModel()

            @Composable
            fun Screen() {
                val model: Model = inject(java.util.Collections.singletonList(System.lineSeparator()))
            }
            """
        )
    }

    @Test
    fun `reports a value of a wrong type`() {
        assertError(
            "inject() passes kotlin.Int to test.Model.id, which takes kotlin.String. " +
                "Requested by Screen.model. Pass a value of the type kotlin.String.",
            """
            class Model(val id: String) : ViewModel()

            @Composable
            fun Screen() {
                val model: Model = inject(1)
            }
            """
        )
    }

    @Test
    fun `reports a nullable value of a non-null parameter`() {
        assertError(
            "inject() passes kotlin.String? to test.Model.id, which takes kotlin.String. " +
                "Requested by Screen.model. Pass a value of the type kotlin.String.",
            """
            class Model(val id: String) : ViewModel()

            @Composable
            fun Screen(id: String?) {
                val model: Model = inject(id)
            }
            """
        )
    }

    @Test
    fun `reports a value of a wrong generic type`() {
        assertError(
            "inject() passes kotlin.collections.List<kotlin.Int> to test.Model.ids, " +
                "which takes kotlin.collections.List<kotlin.String>. Requested by Screen.model. " +
                "Pass a value of the type kotlin.collections.List<kotlin.String>.",
            """
            class Model(val ids: List<String>) : ViewModel()

            @Composable
            fun Screen(ids: List<Int>) {
                val model: Model = inject(ids)
            }
            """
        )
    }

    @Test
    fun `reports too many values`() {
        assertError(
            "inject() passes more values than the constructor of test.Model takes: 2, not 1. " +
                "Requested by Screen.model. Remove the extra values.",
            """
            class Model(val id: String) : ViewModel()

            @Composable
            fun Screen() {
                val model: Model = inject("1", "2")
            }
            """
        )
    }

    @Test
    fun `reports values for a class that is not a ViewModel`() {
        assertError(
            "inject() passes values only to a ViewModel, test.Repo is not one. " +
                "Requested by Screen.repo. Remove the values.",
            """
            class Repo(val id: String)

            @Composable
            fun Screen() {
                val repo: Repo = inject("1")
            }
            """
        )
    }

    @Test
    fun `reports values for an abstract ViewModel`() {
        assertError(
            "inject() cannot pass values to the abstract ViewModel test.Base. " +
                "Requested by Screen.model. Request the class itself.",
            """
            abstract class Base : ViewModel()

            class Model(val id: String) : Base()

            @Composable
            fun Screen() {
                val model: Base = inject("1")
            }
            """
        )
    }

    @Test
    fun `reports values passed as an array`() {
        assertError(
            "inject() needs every value written out, Screen.model passes an array. Write inject(first, second).",
            """
            class Model(val id: String) : ViewModel()

            @Composable
            fun Screen(ids: Array<String>) {
                val model: Model = inject(*ids)
            }
            """
        )
    }

    @Test
    fun `says to pass a missing String to inject`() {
        assertError(
            "Cannot build kotlin.String. Requested by Screen.model -> Model.id. Pass the value to inject(...).",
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
    fun `says to pass a missing enum to inject`() {
        assertError(
            "No implementation of test.Mode. Requested by Screen.model -> Model.mode. " +
                "Add a class that implements it in a module with the com.ioc.di plugin. " +
                "Or pass the value to inject(...).",
            """
            enum class Mode { ADD }

            class Model(val mode: Mode) : ViewModel()

            @Composable
            fun Screen() {
                val model: Model = inject()
            }
            """
        )
    }

    @Test
    fun `says to pass the missing second value to inject`() {
        assertError(
            "Cannot build kotlin.Int. Requested by Screen.model -> Model.count. Pass the value to inject(...).",
            """
            class Model(val id: String, val count: Int) : ViewModel()

            @Composable
            fun Screen() {
                val model: Model = inject("1")
            }
            """
        )
    }

    @Test
    fun `reports a fake that does not take the values`() {
        val library = compile(
            "import androidx.lifecycle.ViewModel\n\nopen class Model(val id: String) : ViewModel()",
            folder.newFolder("library"),
            graph = false,
            name = "Library.kt",
            header = "package library"
        )

        val result = build(
            """
            class FakeModel : library.Model("fake")

            @Composable
            fun Screen() {
                val model: library.Model = inject("1")
            }
            """,
            test = true,
            library = library
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.COMPILATION_ERROR, result.exitCode)
        assertEquals(
            listOf(
                "e: test.FakeModel replaces library.Model and does not take the values of inject(). " +
                    "Requested by Screen.model. Give it the same first parameters."
            ),
            result.messages.lines().filter { it.startsWith("e: ") }
        )
    }
}
