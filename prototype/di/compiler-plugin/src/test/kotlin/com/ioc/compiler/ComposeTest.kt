@file:OptIn(ExperimentalCompilerApi::class)

package com.ioc.compiler

import com.tschuchort.compiletesting.JvmCompilationResult
import com.tschuchort.compiletesting.KotlinCompilation
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.net.URLClassLoader

private const val IMPORTS = """import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.HostDefaultKey
import androidx.compose.runtime.HostDefaultProvider
import androidx.compose.runtime.LocalHostDefaultProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.lifecycle.HasDefaultViewModelProviderFactory
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.enableSavedStateHandles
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

fun composition(): Composition {
    return Composition(NoNodes(), Recomposer(kotlin.coroutines.EmptyCoroutineContext))
}
"""

private const val REPO = """
interface Repo

class RepoImpl : Repo
"""

class ComposeTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun build(
        code: String,
        test: Boolean = false,
        directory: File = folder.root,
        library: JvmCompilationResult? = null,
        graph: Boolean = true
    ): JvmCompilationResult {
        return compile(IMPORTS + code.trimIndent() + HARNESS, directory, test, library, graph, compose = true)
    }

    private fun errors(result: JvmCompilationResult): List<String> {
        assertEquals(result.messages, KotlinCompilation.ExitCode.COMPILATION_ERROR, result.exitCode)
        return result.messages.lines()
            .filter { it.startsWith("e: ") }
            .map { it.replace(Regex("^e: (file://\\S+ )?"), "") }
    }

    private fun assertError(expected: String, code: String, test: Boolean = false) {
        assertEquals(listOf(expected), errors(build(code, test)))
    }

    private fun JvmCompilationResult.run(): List<Any?> {
        assertEquals(messages, KotlinCompilation.ExitCode.OK, exitCode)
        return run(classLoader)
    }

    private fun run(loader: ClassLoader): List<Any?> {
        @Suppress("UNCHECKED_CAST")
        return loader.loadClass("test.TestKt").getMethod("run").invoke(null) as List<Any?>
    }

    private fun failure(result: JvmCompilationResult): String? {
        val thrown = assertThrows(InvocationTargetException::class.java) { result.run() }
        return thrown.targetException.message
    }

    private fun names(values: List<Any?>): List<String?> {
        return values.map { it?.javaClass?.simpleName }
    }

    @Test
    fun `fills default values and locals and keeps them through recomposition`() {
        val values = build(
            REPO + """
            val seen = mutableListOf<Any>()

            @Composable
            fun Screen(step: Int, repo: Repo = inject()) {
                val local: Repo = inject()
                if (step > 0) {
                    seen.add(repo)
                    seen.add(local)
                }
            }

            fun run(): List<Any> {
                val composition = composition()
                fun show(step: Int) {
                    composition.setContent { Screen(step) }
                }
                show(1)
                show(2)
                return seen
            }
            """
        ).run()

        assertEquals(listOf("RepoImpl", "RepoImpl", "RepoImpl", "RepoImpl"), names(values))
        assertEquals(values[0], values[2])
        assertEquals(values[1], values[3])
        assertEquals(false, values[0] === values[1])
    }

    @Test
    fun `does not create what is passed by hand`() {
        val values = build(
            """
            val created = mutableListOf<Any>()

            interface Repo

            class RepoImpl : Repo {
                init {
                    created.add(this)
                }
            }

            @Qualifier("hand")
            class Fake : Repo

            @Composable
            fun Screen(repo: Repo = inject()) {
                created.add(repo.javaClass.simpleName)
            }

            fun run(): List<Any> {
                composition().setContent { Screen(Fake()) }
                return created
            }
            """
        ).run()

        assertEquals(listOf("Fake"), values)
    }

    @Test
    fun `gives one singleton to all places`() {
        val values = build(
            """
            @Singleton
            class Session

            val seen = mutableListOf<Any>()

            @Composable
            fun Screen(first: Session = inject()) {
                val second = inject<Session>()
                seen.add(first)
                seen.add(second)
            }

            fun run(): List<Any> {
                composition().setContent { Screen() }
                composition().setContent { Screen() }
                return seen
            }
            """
        ).run()

        assertEquals(1, values.toSet().size)
        assertEquals(4, values.size)
    }

    @Test
    fun `reads qualifiers of parameters and locals`() {
        val values = build(
            REPO + """
            @Qualifier
            annotation class Offline

            @Offline
            class OfflineRepo : Repo

            @Qualifier("cache")
            class CacheRepo : Repo

            val seen = mutableListOf<Any>()

            @Composable
            fun Screen(repo: Repo = inject(), @Offline offline: Repo = inject()) {
                @Offline
                val local: Repo = inject()
                @Qualifier("cache")
                val cache: Repo = inject()
                seen.add(repo)
                seen.add(offline)
                seen.add(local)
                seen.add(cache)
            }

            fun run(): List<Any> {
                composition().setContent { Screen() }
                return seen
            }
            """
        ).run()

        assertEquals(listOf("RepoImpl", "OfflineRepo", "OfflineRepo", "CacheRepo"), names(values))
    }

    @Test
    fun `creates a lazy dependency on first access and keeps its Lazy`() {
        val values = build(
            """
            val log = mutableListOf<Any>()

            class Heavy {
                init {
                    log.add("created")
                }
            }

            @Composable
            fun Screen(step: Int, heavy: Lazy<Heavy> = inject()) {
                log.add(heavy)
                if (step == 2) {
                    log.add(heavy.value)
                }
            }

            fun run(): List<Any> {
                val composition = composition()
                fun show(step: Int) {
                    composition.setContent { Screen(step) }
                }
                show(1)
                show(2)
                return log
            }
            """
        ).run()

        assertEquals("created", values[2])
        assertEquals(values[0], values[1])
        assertEquals("Heavy", values[3]?.javaClass?.simpleName)
    }

    @Test
    fun `works in a composable lambda of an ordinary function and in an argument`() {
        val values = build(
            REPO + """
            val seen = mutableListOf<Any>()

            @Composable
            fun Show(value: Any) {
                seen.add(value)
            }

            class Screen {
                fun show() {
                    composition().setContent {
                        val repo: Repo = inject()
                        seen.add(repo)
                        Show(inject<RepoImpl>())
                    }
                }
            }

            fun run(): List<Any> {
                Screen().show()
                return seen
            }
            """
        ).run()

        assertEquals(listOf("RepoImpl", "RepoImpl"), names(values))
    }

    @Test
    fun `takes a view model from the owner and clears it with the store`() {
        val values = build(
            """
            class Model : ViewModel() {
                var cleared = false

                override fun onCleared() {
                    cleared = true
                }
            }

            class Owner : ViewModelStoreOwner {
                override val viewModelStore = ViewModelStore()
            }

            val seen = mutableListOf<Any>()

            @Composable
            fun Screen(step: Int, model: Model = inject()) {
                if (step > 0) {
                    seen.add(model)
                }
            }

            fun show(owner: Owner): Composition {
                val composition = composition()
                fun show(step: Int) {
                    composition.setContent {
                        CompositionLocalProvider(LocalViewModelStoreOwner provides owner) { Screen(step) }
                    }
                }
                show(1)
                show(2)
                return composition
            }

            fun run(): List<Any> {
                val owner = Owner()
                show(owner).dispose()
                show(owner)
                val kept = seen.distinct().size
                val cleared = (seen.first() as Model).cleared
                owner.viewModelStore.clear()
                show(Owner())
                return listOf(kept, cleared, (seen.first() as Model).cleared, seen.distinct().size)
            }
            """
        ).run()

        assertEquals(listOf(1, false, true, 2), values)
    }

    @Test
    fun `gives a view model the SavedStateHandle of its owner`() {
        val values = build(
            """
            class Model(val handle: SavedStateHandle) : ViewModel()

            class Owner :
                ViewModelStoreOwner,
                androidx.savedstate.SavedStateRegistryOwner,
                HasDefaultViewModelProviderFactory {
                override val viewModelStore = ViewModelStore()

                override val lifecycle: androidx.lifecycle.Lifecycle =
                    androidx.lifecycle.LifecycleRegistry.createUnsafe(this)

                private val controller = androidx.savedstate.SavedStateRegistryController.create(this)

                override val savedStateRegistry: androidx.savedstate.SavedStateRegistry
                    get() = controller.savedStateRegistry

                override val defaultViewModelProviderFactory: androidx.lifecycle.ViewModelProvider.Factory
                    get() = error("unused")

                override val defaultViewModelCreationExtras: androidx.lifecycle.viewmodel.CreationExtras
                    get() {
                        val extras = androidx.lifecycle.viewmodel.MutableCreationExtras()
                        extras[androidx.lifecycle.SAVED_STATE_REGISTRY_OWNER_KEY] = this
                        extras[androidx.lifecycle.VIEW_MODEL_STORE_OWNER_KEY] = this
                        extras[androidx.lifecycle.DEFAULT_ARGS_KEY] = androidx.savedstate.savedState(mapOf("id" to "42"))
                        return extras
                    }

                init {
                    controller.performRestore(null)
                    enableSavedStateHandles()
                }
            }

            fun run(): List<Any?> {
                val seen = mutableListOf<Any?>()
                composition().setContent {
                    CompositionLocalProvider(LocalViewModelStoreOwner provides Owner()) {
                        val model: Model = inject()
                        seen.add(model.handle.get<String>("id"))
                    }
                }
                return seen
            }
            """
        ).run()

        assertEquals(listOf("42"), values)
    }

    @Test
    fun `says that a view model has no owner`() {
        val result = build(
            """
            class Model : ViewModel()

            @Composable
            fun ProfileScreen(model: Model = inject()) {
            }

            fun run(): List<Any> {
                val host = object : HostDefaultProvider {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T> getHostDefault(key: HostDefaultKey<T>): T {
                        return null as T
                    }
                }
                composition().setContent {
                    CompositionLocalProvider(LocalHostDefaultProvider provides host) { ProfileScreen() }
                }
                return emptyList()
            }
            """
        )

        assertEquals(
            "No ViewModelStoreOwner for the ViewModel of ProfileScreen.model. " +
                "Call it inside setContent or provide LocalViewModelStoreOwner.",
            failure(result)
        )
    }

    @Test
    fun `works in a preview when the graph can create the object`() {
        val values = build(
            REPO + """
            class Model : ViewModel()

            class Owner : ViewModelStoreOwner {
                override val viewModelStore = ViewModelStore()
            }

            val seen = mutableListOf<Any>()

            @Composable
            fun ProfileScreen(repo: Repo = inject(), model: Model = inject()) {
                seen.add(repo)
                seen.add(model)
            }

            fun run(): List<Any> {
                composition().setContent {
                    CompositionLocalProvider(
                        LocalInspectionMode provides true,
                        LocalViewModelStoreOwner provides Owner()
                    ) { ProfileScreen() }
                }
                return seen
            }
            """
        ).run()

        assertEquals(listOf("RepoImpl", "Model"), names(values))
    }

    private fun previewFailure(code: String, graph: Boolean = true): Throwable {
        val result = build(
            code + """

            class Owner : ViewModelStoreOwner {
                override val viewModelStore = ViewModelStore()
            }

            fun run(): List<Any> {
                composition().setContent {
                    CompositionLocalProvider(
                        LocalInspectionMode provides true,
                        LocalViewModelStoreOwner provides Owner()
                    ) { ProfileScreen() }
                }
                return emptyList()
            }
            """.trimIndent(),
            graph = graph
        )
        return assertThrows(InvocationTargetException::class.java) { result.run() }.targetException
    }

    private fun failureWithoutGraph(code: String): String? {
        val result = build(
            REPO + code + """

            fun run(): List<Any> {
                composition().setContent { Screen() }
                return emptyList()
            }
            """.trimIndent(),
            graph = false
        )
        return failure(result)
    }

    @Test
    fun `says that the program has no graph when inject needs one`() {
        val message = failureWithoutGraph(
            """
            @Composable
            fun Screen(repo: Repo = inject()) {}
            """
        )

        assertEquals(
            "Cannot build test.Repo, this program has no graph. Requested by Screen.repo. " +
                "Set ioc { graph.set(true) } in the module that builds the framework or executable.",
            message
        )
    }

    @Test
    fun `says that the program has no graph when a view model needs one`() {
        val result = build(
            """
            class Model : ViewModel()

            class Owner : ViewModelStoreOwner {
                override val viewModelStore = ViewModelStore()
            }

            @Composable
            fun Screen(model: Model = inject()) {}

            fun run(): List<Any> {
                composition().setContent {
                    CompositionLocalProvider(LocalViewModelStoreOwner provides Owner()) { Screen() }
                }
                return emptyList()
            }
            """,
            graph = false
        )

        assertEquals(
            "Cannot build test.Model, this program has no graph. Requested by Screen.model. " +
                "Set ioc { graph.set(true) } in the module that builds the framework or executable.",
            failure(result)
        )
    }

    @Test
    fun `says that a preview cannot create a dependency`() {
        val thrown = previewFailure(
            """
            class Broken {
                init {
                    error("no database")
                }
            }

            @Composable
            fun ProfileScreen(broken: Broken = inject()) {
            }
            """.trimIndent()
        )

        assertEquals(
            "inject() does not work in a preview: ProfileScreen.broken. Pass the value as an argument.",
            thrown.message
        )
        assertEquals("no database", thrown.cause?.message)
    }

    @Test
    fun `says that a preview cannot create a view model`() {
        val thrown = previewFailure(
            """
            class Model : ViewModel() {
                init {
                    error("no database")
                }
            }

            @Composable
            fun ProfileScreen(model: Model = inject()) {
            }
            """.trimIndent()
        )

        assertEquals(
            "inject() does not work in a preview: ProfileScreen.model. Pass the value as an argument.",
            thrown.message
        )
        assertEquals("no database", generateSequence(thrown) { it.cause }.last().message)
    }

    @Test
    fun `says that a preview of a library has no graph`() {
        val thrown = previewFailure(
            """
            class Heavy

            @Composable
            fun ProfileScreen(heavy: Heavy = inject()) {
            }
            """.trimIndent(),
            graph = false
        )

        assertEquals(
            "inject() does not work in a preview: ProfileScreen.heavy. Pass the value as an argument.",
            thrown.message
        )
        assertEquals("com/ioc/generated/Graph", thrown.cause?.message)
    }

    @Test
    fun `asks to run before the compose compiler`() {
        val result = compile(
            IMPORTS + REPO + """
            @Composable
            fun ProfileScreen(repo: Repo = inject()) {
                val local: Repo = inject()
            }
            """.trimIndent(),
            folder.root,
            compose = true,
            composeFirst = true
        )
        val message = " was already changed by the Compose compiler plugin, com.ioc.di has to run first. " +
            "Keep -Xcompiler-plugin-order=com.ioc.di>androidx.compose.compiler.plugins.kotlin " +
            "in the compiler arguments."

        assertEquals(
            listOf("inject() in ProfileScreen$message"),
            errors(result)
        )
    }

    @Test
    fun `rejects a qualifier when inject is not the whole value`() {
        val result = build(
            REPO + """
            @Qualifier
            annotation class Offline

            @Composable
            fun Show(value: Any): Any {
                return value
            }

            @Composable
            fun ProfileScreen(
                fake: Boolean,
                @Offline default: Repo = if (fake) RepoImpl() else inject()
            ) {
                @Offline
                val branch: Repo = if (fake) inject() else RepoImpl()
                @Offline
                val cast = inject<Repo>() as Any
                @Offline
                val argument = Show(inject<Repo>())
                @Offline
                val lambda: @Composable () -> Unit = { val inner: Repo = inject() }
            }
            """
        )
        val message = " has the qualifier @Offline, but inject() is not its whole value. " +
            "Set a qualified variable to inject() itself."

        assertEquals(
            listOf("argument", "branch", "cast", "default", "lambda").map { "ProfileScreen.$it$message" },
            errors(result).filter { "qualifier" in it }.sorted()
        )
    }

    @Test
    fun `rejects a qualifier on a composable getter`() {
        val result = build(
            REPO + """
            @Qualifier
            annotation class Offline

            class Screen {
                @Offline
                val repo: Repo
                    @Composable get() = inject()
            }
            """
        )

        assertEquals(
            listOf(
                "Screen.repo has the qualifier @Offline, but inject() is not its whole value. " +
                    "Set a qualified variable to inject() itself."
            ),
            errors(result).filter { "qualifier" in it }
        )
    }

    @Test
    fun `rejects a qualifier of a member that holds inject in a lambda or on its getter`() {
        val result = build(
            REPO + """
            @Qualifier
            annotation class Offline

            class Screen {
                @get:Offline
                val getter: Repo
                    @Composable get() = inject()

                @Offline
                val lambda: @Composable () -> Repo = { inject() }
            }
            """
        )
        val message = " has the qualifier @Offline, but inject() is not its whole value. " +
            "Set a qualified variable to inject() itself."

        assertEquals(
            listOf("Screen.getter$message", "Screen.lambda$message"),
            errors(result).filter { "qualifier" in it }.sorted()
        )
    }

    @Test
    fun `reads the qualifier of what is assigned later`() {
        val values = build(
            REPO + """
            @Qualifier
            annotation class Offline

            @Offline
            class OfflineRepo : Repo

            class Holder {
                @Offline
                lateinit var member: Repo

                @set:Offline
                lateinit var setter: Repo
            }

            val seen = mutableListOf<Any>()

            @Composable
            fun ProfileScreen() {
                @Offline
                val late: Repo
                late = inject()
                @Offline
                var changed: Repo = RepoImpl()
                changed = inject()
                @Offline
                var delegated: Repo by mutableStateOf<Repo>(RepoImpl())
                delegated = inject()
                val holder = Holder()
                holder.member = inject()
                holder.setter = inject()
                seen.addAll(listOf(late, changed, delegated, holder.member, holder.setter))
            }

            fun run(): List<Any> {
                composition().setContent { ProfileScreen() }
                return seen.take(5)
            }
            """
        ).run()

        assertEquals(List(5) { "OfflineRepo" }, names(values))
        assertEquals(
            listOf("changed", "delegated", "late", "member", "setter")
                .map { "ProfileScreen.$it -> @Offline OfflineRepo (test)" },
            File(folder.root, "report.txt").readLines()
        )
    }

    @Test
    fun `rejects a qualifier when what is assigned later is not inject itself`() {
        val result = build(
            REPO + """
            @Qualifier
            annotation class Offline

            class Holder {
                @Offline
                lateinit var member: Repo
            }

            @Composable
            fun ProfileScreen(fake: Boolean) {
                @Offline
                val late: Repo
                late = if (fake) RepoImpl() else inject()
                Holder().member = if (fake) RepoImpl() else inject()
            }
            """
        )
        val message = " has the qualifier @Offline, but inject() is not its whole value. " +
            "Set a qualified variable to inject() itself."

        assertEquals(
            listOf("ProfileScreen.late$message", "ProfileScreen.member$message"),
            errors(result).filter { "qualifier" in it }.sorted()
        )
    }

    @Test
    fun `reports only the type of a rejected call in a qualified value`() {
        val result = build(
            REPO + """
            @Qualifier
            annotation class Offline

            @Composable
            fun ProfileScreen() {
                @Offline
                val value = inject<Repo?>() as Any
            }
            """
        )

        assertEquals(listOf("inject() does not support the type of ProfileScreen.inject()."), errors(result))
    }

    @Test
    fun `reads the qualifier of a delegated local`() {
        val values = build(
            REPO + """
            @Qualifier
            annotation class Offline

            @Offline
            class OfflineRepo : Repo

            val seen = mutableListOf<Any>()

            @Composable
            fun ProfileScreen() {
                @Offline
                val offline by inject<Lazy<Repo>>()
                val online by inject<Lazy<Repo>>()
                seen.add(offline)
                seen.add(online)
            }

            fun run(): List<Any> {
                composition().setContent { ProfileScreen() }
                return seen
            }
            """
        ).run()

        assertEquals(listOf("OfflineRepo", "RepoImpl"), names(values))
        assertEquals(
            listOf(
                "ProfileScreen.offline -> lazy @Offline OfflineRepo (test)",
                "ProfileScreen.online -> lazy RepoImpl (test)"
            ),
            File(folder.root, "report.txt").readLines()
        )
    }

    @Test
    fun `rejects a local class`() {
        val result = build(
            """
            @Composable
            fun ProfileScreen() {
                class Local
                val local: Local = inject()
                val lazy: Lazy<Local> = inject()
            }
            """
        )

        assertEquals(
            listOf(
                "inject() does not support the type of ProfileScreen.local.",
                "kotlin.Lazy<test.ProfileScreen.Local> is not supported, " +
                    "Lazy<T> needs a class that the graph creates. Requested by ProfileScreen.lazy."
            ),
            errors(result)
        )
    }

    @Test
    fun `rejects a field of a local class`() {
        val result = build(
            """
            fun run(): List<Any> {
                class Local
                class Screen {
                    @Inject
                    lateinit var local: Local
                }
                return emptyList()
            }
            """
        )

        assertEquals(listOf("@Inject is not supported in the local class Screen."), errors(result))
    }

    @Test
    fun `takes the view model of the owner that is there now`() {
        val values = build(
            """
            class Model : ViewModel()

            class Owner : ViewModelStoreOwner {
                override val viewModelStore = ViewModelStore()
            }

            val seen = mutableListOf<Any>()

            @Composable
            fun Screen(owner: Owner, model: Model = inject()) {
                seen.add(model)
            }

            fun run(): List<Any> {
                val first = Owner()
                val second = Owner()
                val composition = composition()
                fun show(owner: Owner) {
                    composition.setContent {
                        CompositionLocalProvider(LocalViewModelStoreOwner provides owner) { Screen(owner) }
                    }
                }
                show(first)
                show(second)
                show(first)
                return listOf(seen.size, seen[0] === seen[1], seen[0] === seen[2])
            }
            """
        ).run()

        assertEquals(listOf(3, false, true), values)
    }

    @Test
    fun `keeps the object of a key in a loop`() {
        val values = build(
            """
            class Session

            val seen = mutableListOf<Any>()

            @Composable
            fun Screen(ids: List<Int>) {
                for (id in ids) {
                    key(id) {
                        val session: Session = inject()
                        seen.add(session)
                    }
                }
            }

            fun run(): List<Any> {
                val composition = composition()
                fun show(ids: List<Int>) {
                    composition.setContent { Screen(ids) }
                }
                show(listOf(1, 2))
                show(listOf(2, 1))
                return listOf(seen[0] === seen[1], seen[0] === seen[3], seen[1] === seen[2])
            }
            """
        ).run()

        assertEquals(listOf(false, true, true), values)
    }

    @Test
    fun `works in inline and crossinline lambdas, an interface default and a reference`() {
        val values = build(
            REPO + """
            val seen = mutableListOf<Any>()

            @Composable
            inline fun Inline(content: @Composable () -> Unit) {
                content()
            }

            @Composable
            inline fun Crossinline(crossinline content: @Composable () -> Unit) {
                Inline { content() }
            }

            interface Screen {
                @Composable
                fun Show(repo: Repo = inject()) {
                    seen.add(repo)
                }
            }

            fun run(): List<Any> {
                composition().setContent {
                    Inline { val first: Repo = inject(); seen.add(first) }
                    Crossinline { val second: Repo = inject(); seen.add(second) }
                    object : Screen {}.Show()
                    val create: @Composable () -> RepoImpl = ::inject
                    seen.add(create())
                }
                return seen
            }
            """
        ).run()

        assertEquals(listOf("RepoImpl", "RepoImpl", "RepoImpl", "RepoImpl"), names(values))
    }

    @Test
    fun `says that the plugin is missing`() {
        val result = compile(
            IMPORTS + """
            fun run(): List<Any> {
                composition().setContent { inject<String>() }
                return emptyList()
            }
            """.trimIndent() + HARNESS,
            folder.root,
            graph = false,
            compose = true,
            plugin = false
        )

        assertEquals(
            "inject() was not replaced, apply the com.ioc.di Gradle plugin to this module.",
            failure(result)
        )
    }

    @Test
    fun `names the screen and the parameter of a request`() {
        assertError(
            "No implementation of test.Repo. Requested by ProfileScreen.repo -> Service.repo. " +
                "Add a class that implements it in a module with the com.ioc.di plugin.",
            """
            interface Repo

            class Service(val repo: Repo)

            @Composable
            fun ProfileScreen(repo: Service = inject()) {
            }
            """
        )
    }

    @Test
    fun `names locals and unnamed requests in members and lambdas`() {
        val result = build(
            """
            interface First

            interface Second

            class Screen {
                fun show() {
                    composition().setContent {
                        val first: First = inject()
                        println(inject<Second>())
                    }
                }
            }
            """
        )

        assertEquals(
            listOf(
                "No implementation of test.Second. Requested by Screen.show.inject(). " +
                    "Add a class that implements it in a module with the com.ioc.di plugin.",
                "No implementation of test.First. Requested by Screen.show.first. " +
                    "Add a class that implements it in a module with the com.ioc.di plugin."
            ).sorted(),
            errors(result).sorted()
        )
    }

    @Test
    fun `rejects inject outside a composable`() {
        assertEquals(
            listOf(
                "Functions which invoke @Composable functions must be marked with the @Composable annotation",
                "@Composable invocations can only happen from the context of a @Composable function"
            ),
            errors(
                build(
                    REPO + """
                    fun screen() {
                        val repo: Repo = inject()
                    }
                    """
                )
            )
        )
    }

    @Test
    fun `rejects a type that is not known`() {
        assertError(
            "inject() needs a known type, ProfileScreen.value has the type parameter T.",
            """
            @Composable
            fun <T> ProfileScreen(value: T = inject()) {
            }
            """
        )
    }

    @Test
    fun `rejects unsupported types`() {
        assertEquals(
            listOf(
                "inject() does not support the type of ProfileScreen.names.",
                "inject() does not support the type of ProfileScreen.missing.",
                "kotlin.Lazy<kotlin.collections.List<kotlin.String>> is not supported, " +
                    "Lazy<T> needs a class that the graph creates. Requested by ProfileScreen.lazy."
            ),
            errors(
                build(
                    REPO + """
                    @Composable
                    fun ProfileScreen(
                        names: List<String> = inject(),
                        missing: Repo? = inject(),
                        lazy: Lazy<List<String>> = inject()
                    ) {
                    }
                    """
                )
            )
        )
    }

    @Test
    fun `asks for the import that the index needs`() {
        val result = compile(
            "import androidx.compose.runtime.Composable\n" + REPO + """
            @Composable
            fun ProfileScreen(repo: Repo = com.ioc.inject()) {
            }
            """.trimIndent(),
            folder.root,
            compose = true
        )

        assertEquals(
            listOf(
                "ProfileScreen.repo calls inject() without import com.ioc.inject, " +
                    "the graph finds the call by the import."
            ),
            errors(result)
        )
    }

    @Test
    fun `counts unnamed requests of different types in one function`() {
        val result = build(
            """
            class First

            class Second

            @Composable
            fun ProfileScreen() {
                println(inject<First>())
                println(inject<Second>())
            }
            """
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        assertEquals(
            listOf("ProfileScreen.inject() -> First (test)", "ProfileScreen.inject() -> Second (test)"),
            File(folder.root, "report.txt").readLines()
        )
        assertEquals("2 injections, 2 objects", File(folder.root, "summary.txt").readText())
    }

    @Test
    fun `rejects several qualifiers on a local`() {
        val result = build(
            REPO + """
            @Qualifier
            annotation class Offline

            @Qualifier
            annotation class Online

            @Composable
            fun ProfileScreen() {
                @Offline
                @Online
                val repo: Repo = inject()
            }
            """
        )

        assertEquals(
            listOf(
                "Several qualifiers on ProfileScreen.repo: @Offline, @Online.",
                "No implementation of @Offline test.Repo. Requested by ProfileScreen.repo. " +
                    "Implementations with other qualifiers: test.RepoImpl."
            ),
            errors(result)
        )
    }

    @Test
    fun `rejects a lazy view model`() {
        assertError(
            "Lazy<T> does not support the ViewModel test.Model. Requested by ProfileScreen.model. " +
                "A ViewModel field is already filled on first access.",
            """
            class Model : ViewModel()

            @Composable
            fun ProfileScreen(model: Lazy<Model> = inject()) {
            }
            """
        )
    }

    @Test
    fun `checks the requests of a library in the graph module`() {
        val library = build(
            """
            interface Repo

            @Composable
            fun ProfileScreen(repo: Repo = inject()) {
            }
            """,
            directory = folder.newFolder("library"),
            graph = false
        )
        val result = build("", directory = folder.newFolder("app"), library = library)

        assertEquals(
            listOf(
                "No implementation of test.Repo. Requested by ProfileScreen.repo. " +
                    "Add a class that implements it in a module with the com.ioc.di plugin."
            ),
            errors(result)
        )
    }

    @Test
    fun `throws on a missing implementation in a test graph`() {
        val result = build(
            """
            interface Repo

            fun run(): List<Any> {
                composition().setContent { val repo: Repo = inject() }
                return emptyList()
            }
            """,
            test = true
        )

        assertEquals(
            "No implementation of test.Repo. Add a class that implements it in a module with the com.ioc.di plugin.",
            failure(result)
        )
    }

    @Test
    fun `uses fakes of the test graph`() {
        val library = build(
            REPO + """
            @Composable
            fun Screen(repo: Repo = inject()) {
                seen.add(repo)
            }

            val seen = mutableListOf<Any>()
            """,
            directory = folder.newFolder("main"),
            graph = false
        )
        val result = compile(
            """
            import androidx.compose.runtime.Composable

            class Fake : Repo

            fun run(): List<Any> {
                composition().setContent { Screen() }
                return seen
            }
            """.trimIndent(),
            folder.newFolder("test"),
            test = true,
            library = library,
            name = "Fakes.kt",
            compose = true
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        val loader = URLClassLoader(
            arrayOf(result.outputDirectory.toURI().toURL(), library.outputDirectory.toURI().toURL()),
            javaClass.classLoader
        )
        @Suppress("UNCHECKED_CAST")
        val values = loader.loadClass("test.FakesKt").getMethod("run").invoke(null) as List<Any>
        assertEquals(listOf("Fake"), names(values))
    }

    @Test
    fun `reports composable requests`() {
        build(
            REPO + """
            class Model(val repo: Repo) : ViewModel()

            class Heavy

            @Composable
            fun ProfileScreen(model: Model = inject(), heavy: Lazy<Heavy> = inject()) {
                val repo: Repo = inject()
            }
            """
        ).let { assertEquals(it.messages, KotlinCompilation.ExitCode.OK, it.exitCode) }

        assertEquals(
            listOf(
                "Model.repo -> RepoImpl (test)",
                "ProfileScreen.heavy -> lazy Heavy (test)",
                "ProfileScreen.model -> Model (test), ViewModel",
                "ProfileScreen.repo -> RepoImpl (test)"
            ),
            File(folder.root, "report.txt").readLines()
        )
        assertEquals("4 injections, 3 objects", File(folder.root, "summary.txt").readText())
        assertEquals(
            "// Model.repo, ProfileScreen.repo",
            File(folder.root, "Graph.kt").readLines().first { it.contains("ProfileScreen.repo") }
        )
    }

    @Test
    fun `keeps a composable skippable`() {
        val metrics = folder.newFolder("metrics")
        val result = compile(
            IMPORTS + REPO + """
            @Composable
            fun Plain(step: Int) {
            }

            @Composable
            fun Injected(step: Int, repo: RepoImpl = inject()) {
            }
            """.trimIndent(),
            folder.root,
            compose = true,
            metrics = metrics
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        val functions = metrics.listFiles().orEmpty().single { it.name.endsWith("composables.txt") }
            .readLines()
            .filter { "fun " in it }
        assertEquals(
            listOf(
                "restartable skippable fun test.Plain(",
                "restartable skippable fun test.Injected("
            ),
            functions
        )
    }
}
