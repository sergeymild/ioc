@file:OptIn(ExperimentalCompilerApi::class)

package com.ioc.compiler

import com.tschuchort.compiletesting.JvmCompilationResult
import com.tschuchort.compiletesting.KotlinCompilation
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val HEADER = """import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.SAVED_STATE_REGISTRY_OWNER_KEY
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.VIEW_MODEL_STORE_OWNER_KEY
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.enableSavedStateHandles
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

class Activity(saved: androidx.savedstate.SavedState? = null) :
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
            return extras
        }

    init {
        controller.performRestore(saved)
        enableSavedStateHandles()
    }

    fun save(): androidx.savedstate.SavedState {
        val state = androidx.savedstate.savedState()
        controller.performSave(state)
        return state
    }
}

class SheetOwner(override val viewModelStore: ViewModelStore, private val parent: Activity) :
    ViewModelStoreOwner,
    HasDefaultViewModelProviderFactory {
    override val defaultViewModelProviderFactory: androidx.lifecycle.ViewModelProvider.Factory
        get() = parent.defaultViewModelProviderFactory

    override val defaultViewModelCreationExtras: androidx.lifecycle.viewmodel.CreationExtras
        get() = parent.defaultViewModelCreationExtras
}

fun show(owner: ViewModelStoreOwner, content: @Composable () -> Unit) {
    Composition(NoNodes(), Recomposer(kotlin.coroutines.EmptyCoroutineContext)).setContent {
        CompositionLocalProvider(LocalViewModelStoreOwner provides owner) { content() }
    }
}
"""

class ViewModelKeyTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun build(code: String): JvmCompilationResult {
        return compile(HEADER + code.trimIndent() + HARNESS, folder.newFolder(), compose = true)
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

    @Test
    fun `gives every key of sheets that share the extras its own ViewModel and SavedStateHandle`() {
        val result = build(
            """
            class Form(val category: String, val handle: SavedStateHandle) : ViewModel()

            @OptIn(GeneratedInjectApi::class)
            @Composable
            @PassedArguments("category")
            fun injectForm(category: String, key: String? = null): Form {
                val form: Form = injectGenerated(category, key = key)
                return form
            }

            var form: Form? = null

            fun sheet(activity: Activity, store: ViewModelStore, category: String, key: String): Form {
                show(SheetOwner(store, activity)) {
                    val model = injectForm(category, key = key)
                    form = model
                }
                return checkNotNull(form)
            }

            fun run(): List<Any?> {
                val activity = Activity()
                val first = ViewModelStore()
                val a = sheet(activity, first, "A", "a")
                a.handle["name"] = "typed in A"
                first.clear()
                val second = ViewModelStore()
                val b = sheet(activity, second, "B", "b")
                val empty = b.handle.get<String>("name")
                b.handle["name"] = "typed in B"
                val rotated = sheet(activity, second, "other", "b")
                val restored = sheet(Activity(activity.save()), ViewModelStore(), "B", "b")
                return listOf(
                    a.category,
                    b.category,
                    empty,
                    rotated === b,
                    restored === b,
                    restored.handle.get<String>("name")
                )
            }
            """
        )

        assertEquals(listOf("A", "B", null, true, false, "typed in B"), result.run())
    }

    @Test
    fun `gives two keys of one owner two ViewModels and reads a key once`() {
        val result = build(
            """
            class Form(val category: String, val handle: SavedStateHandle) : ViewModel()

            @OptIn(GeneratedInjectApi::class)
            @Composable
            @PassedArguments("category")
            fun injectForm(category: String, key: String? = null): Form {
                val form: Form = injectGenerated(category, key = key)
                return form
            }

            class Plain : ViewModel()

            var reads = 0

            fun key(value: String): String {
                reads++
                return value
            }

            val seen = mutableListOf<ViewModel>()

            fun run(): List<Any?> {
                val activity = Activity()
                show(activity) {
                    val first: Form = injectForm("A", key = key("a"))
                    val second: Form = injectForm("B", key = key("b"))
                    val plain: Plain = inject(key = "a")
                    val again: Form = injectForm("C", key = "a")
                    val none: Form = injectForm("D")
                    seen.addAll(listOf(first, second, again, none, plain))
                }
                val forms = seen.filterIsInstance<Form>()
                forms[0].handle["name"] = "a"
                return listOf(
                    forms.map { it.category },
                    forms[0] === forms[2],
                    forms[1].handle.get<String>("name"),
                    forms[3].handle.get<String>("name"),
                    reads,
                    seen.last().javaClass.simpleName
                )
            }
            """
        )

        assertEquals(listOf(listOf("A", "B", "A", "D"), true, null, null, 2, "Plain"), result.run())
    }

    @Test
    fun `reports a key for a class that is not a ViewModel`() {
        assertError(
            "inject() takes a key only for a ViewModel, test.Repo is not one. Requested by Screen.repo. " +
                "Remove the key.",
            """
            class Repo

            @Composable
            fun Screen() {
                val repo: Repo = inject(key = "a")
            }
            """
        )
    }

    @Test
    fun `does not take a key without its name`() {
        assertError(
            "Argument type mismatch: actual type is 'String', but 'PassKeyByName' was expected.",
            """
            class Form : ViewModel()

            @Composable
            fun Screen() {
                val form: Form = inject("a")
            }
            """
        )
    }
}
