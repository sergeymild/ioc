@file:OptIn(ExperimentalCompilerApi::class)

package com.ioc.compiler

import com.tschuchort.compiletesting.JvmCompilationResult
import com.tschuchort.compiletesting.KotlinCompilation
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.URLClassLoader

class AndroidContextTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val android by lazy {
        compile(
            "",
            folder.newFolder("android"),
            graph = false,
            packages = mapOf(
                "android.content" to "abstract class Context\n\n" +
                    "abstract class BroadcastReceiver\n\n" +
                    "abstract class ContentProvider",
                "android.app" to "open class Application : android.content.Context() {\n" +
                    "    open fun onCreate() {\n    }\n}\n\n" +
                    "open class Activity : android.content.Context()\n\n" +
                    "open class Service : android.content.Context()"
            ),
            header = "package stubs",
            plugin = false
        )
    }

    private fun build(code: String, compose: Boolean = false): JvmCompilationResult {
        return compile(code, folder.newFolder(), library = android, compose = compose)
    }

    private fun load(result: JvmCompilationResult, name: String): Any {
        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        val urls = arrayOf(result.outputDirectory.toURI().toURL(), android.outputDirectory.toURI().toURL())
        val loader = URLClassLoader(urls, javaClass.classLoader)
        return loader.loadClass("test.$name").getDeclaredConstructor().newInstance()
    }

    private fun report(result: JvmCompilationResult, name: String): String {
        return File(result.outputDirectory.parentFile, name).readText()
    }

    private fun assertError(expected: String, code: String) {
        val result = build(code)

        assertEquals(result.messages, KotlinCompilation.ExitCode.COMPILATION_ERROR, result.exitCode)
        assertEquals(
            result.messages,
            listOf("e: $expected"),
            result.messages.lines().filter { it.startsWith("e: ") }
        )
    }

    @Test
    fun `gives Context and Application wherever the graph resolves`() {
        val result = build(
            """
            import android.app.Application
            import android.content.Context
            import androidx.compose.runtime.Composable
            import com.ioc.inject

            class Notifier(val context: Context, val optional: Context? = null)

            class Store(val application: Application)

            @Dependency
            fun store(application: Application): Store {
                return Store(application)
            }

            class Screen {
                @Inject
                lateinit var context: Context

                @Inject
                lateinit var notifier: Notifier

                @Inject
                lateinit var store: Store

                @Inject
                lateinit var later: Lazy<Application>
            }

            @Composable
            fun Title() {
                val context: Context = inject()
            }
            """,
            compose = true
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        assertEquals(
            """
            Notifier.context -> androidContext() (com.ioc)
            Notifier.optional -> androidContext() (com.ioc)
            Screen.context -> androidContext() (com.ioc)
            Screen.later -> lazy androidApplication() (com.ioc)
            Screen.notifier -> Notifier (test)
            Screen.store -> store() (test)
            Title.context -> androidContext() (com.ioc)
            store.application -> androidApplication() (com.ioc)
            """.trimIndent(),
            report(result, "report.txt")
        )
        val graph = report(result, "Graph.kt")
        assertEquals(
            graph,
            true,
            graph.contains("fun androidContext(): Context = com.ioc.androidContext()")
        )
    }

    @Test
    fun `lets a provider win over the application`() {
        val result = build(
            """
            import android.content.Context

            class Own : Context()

            @Dependency
            fun own(): Context {
                return Own()
            }

            class Screen {
                @Inject
                lateinit var context: Context
            }
            """
        )

        assertEquals("test.Own", load(result, "Screen").read("context").javaClass.name)
    }

    @Test
    fun `needs a provider for a qualified Context`() {
        assertError(
            "No implementation of @Activity android.content.Context. Requested by Screen.context. " +
                "Add a @Dependency @Activity function or property that returns it.",
            """
            @Qualifier
            annotation class Activity

            class Screen {
                @Inject
                @Activity
                lateinit var context: android.content.Context
            }
            """
        )
    }

    @Test
    fun `does not build an Application of the project`() {
        assertError(
            "Cannot build test.App, it is created by Android. Requested by Screen.app. " +
                "Request android.app.Application or add a @Dependency function or property that returns test.App.",
            """
            class App : android.app.Application()

            class Screen {
                @Inject
                lateinit var app: App
            }
            """
        )
        assertError(
            "Cannot build test.App, it is created by Android. Requested by Screen.repo -> Repo.app. " +
                "Request android.app.Application or add a @Dependency function or property that returns test.App.",
            """
            class App : android.app.Application()

            class Repo(val app: App)

            class Screen {
                @Inject
                lateinit var repo: Repo
            }
            """
        )
        assertError(
            "Cannot build test.App, it is created by Android. Requested by Screen.repo -> repo.app. " +
                "Request android.app.Application or add a @Dependency function or property that returns test.App.",
            """
            class App : android.app.Application()

            class Repo

            @Dependency
            fun repo(app: App): Repo {
                return Repo()
            }

            class Screen {
                @Inject
                lateinit var repo: Repo
            }
            """
        )
        val result = build(
            """
            import androidx.compose.runtime.Composable
            import com.ioc.inject

            class App : android.app.Application()

            @Composable
            fun Title() {
                val app: App = inject()
            }
            """,
            compose = true
        )

        assertEquals(
            result.messages,
            listOf(
                "e: Cannot build test.App, it is created by Android. Requested by Title.app. " +
                    "Request android.app.Application or add a @Dependency function or property that returns test.App."
            ),
            result.messages.lines().filter { it.startsWith("e: ") }
        )
    }

    @Test
    fun `does not build the other components of Android`() {
        val components = listOf(
            "android.app.Activity()",
            "android.app.Service()",
            "android.content.BroadcastReceiver()",
            "android.content.ContentProvider()"
        )
        for (component in components) {
            assertError(
                "Cannot build test.Component, it is created by Android. Requested by Screen.component. " +
                    "Add a @Dependency function or property that returns test.Component.",
                """
                class Component : $component

                class Screen {
                    @Inject
                    lateinit var component: Component
                }
                """
            )
        }
    }

    @Test
    fun `takes a provider or the default for a component of the project`() {
        val result = build(
            """
            class App : android.app.Application()

            class Home : android.app.Activity()

            @Dependency
            fun home(): Home {
                return Home()
            }

            class Repo(val home: Home, val app: App? = null)

            class Screen {
                @Inject
                lateinit var repo: Repo
            }
            """
        )

        val repo = load(result, "Screen").read("repo")

        assertEquals(null, repo.javaClass.getMethod("getApp").invoke(repo))
        assertEquals(
            "Repo.app -> default\nRepo.home -> home() (test)\nScreen.repo -> Repo (test)",
            report(result, "report.txt")
        )
    }

    @Test
    fun `creates one object for a field of an Application that two threads read at once`() {
        val result = build(
            """
            import android.app.Application

            object Counter {
                @JvmField
                var created = 0

                lateinit var app: App

                @JvmField
                var free = false
            }

            class Repo {
                init {
                    Thread.sleep(100)
                    Counter.created++
                }
            }

            class First {
                init {
                    val other = kotlin.concurrent.thread { Counter.app.second }
                    other.join(5000)
                    Counter.free = !other.isAlive
                }
            }

            class Second

            class App : Application() {
                @Inject
                lateinit var repo: Repo

                @Inject
                lateinit var first: First

                @Inject
                lateinit var second: Second
            }

            fun run(): List<Any> {
                val app = App()
                Counter.app = app
                val seen = arrayOfNulls<Repo>(2)
                val reader = kotlin.concurrent.thread { seen[0] = app.repo }
                Thread.sleep(20)
                app.onCreate()
                seen[1] = app.repo
                reader.join()
                return listOf(Counter.created, seen[0] === seen[1], Counter.free)
            }
            """
        )
        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        val urls = arrayOf(result.outputDirectory.toURI().toURL(), android.outputDirectory.toURI().toURL())
        val loader = URLClassLoader(urls, javaClass.classLoader)

        assertEquals(listOf(1, true, true), loader.loadClass("test.TestKt").getMethod("run").invoke(null))
    }

    @Test
    fun `creates a field of an Application again on another thread after its constructor threw`() {
        val result = build(
            """
            import android.app.Application

            object Counter {
                @JvmField
                var created = 0
            }

            class Repo {
                init {
                    Counter.created++
                    check(Counter.created > 1) { "first" }
                }
            }

            class App : Application() {
                @Inject
                lateinit var repo: Repo
            }

            fun run(): List<Any?> {
                val app = App()
                val failure = runCatching { app.repo }.exceptionOrNull()?.message
                var repo: Repo? = null
                val reader = kotlin.concurrent.thread(isDaemon = true) { repo = app.repo }
                reader.join(5000)
                return listOf(failure, reader.isAlive, repo != null, Counter.created)
            }
            """
        )
        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        val urls = arrayOf(result.outputDirectory.toURI().toURL(), android.outputDirectory.toURI().toURL())
        val loader = URLClassLoader(urls, javaClass.classLoader)

        assertEquals(listOf("first", false, true, 2), loader.loadClass("test.TestKt").getMethod("run").invoke(null))
    }

    @Test
    fun `fills a field of an Application that a base class reads in its constructor`() {
        val result = build(
            """
            import android.app.Application

            object Counter {
                @JvmField
                var created = 0
            }

            class Repo {
                init {
                    Counter.created++
                }
            }

            abstract class Base : Application() {
                init {
                    read()
                }

                open fun read() {
                }
            }

            class App : Base() {
                @Inject
                lateinit var repo: Repo

                lateinit var early: Repo

                override fun read() {
                    early = repo
                }
            }

            fun run(): List<Any> {
                val app = App()
                app.onCreate()
                val field = App::class.java.getDeclaredField("repo")
                return listOf(
                    app.early === app.repo,
                    Counter.created,
                    java.lang.reflect.Modifier.isVolatile(field.modifiers)
                )
            }
            """
        )
        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        val urls = arrayOf(result.outputDirectory.toURI().toURL(), android.outputDirectory.toURI().toURL())
        val loader = URLClassLoader(urls, javaClass.classLoader)

        assertEquals(listOf(true, 1, true), loader.loadClass("test.TestKt").getMethod("run").invoke(null))
    }

    @Test
    fun `keeps a field of an Application without a Lazy, a lambda or a class`() {
        val result = build(
            """
            import android.app.Application

            object Counter {
                @JvmField
                var created = 0
            }

            class Repo {
                init {
                    Counter.created++
                }
            }

            class App : Application() {
                @Inject
                lateinit var repo: Repo
            }

            fun run(): List<Any> {
                val app = App()
                val own = Repo()
                app.repo = own
                app.onCreate()
                return listOf(app.repo === own, Counter.created)
            }
            """
        )
        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        val urls = arrayOf(result.outputDirectory.toURI().toURL(), android.outputDirectory.toURI().toURL())
        val loader = URLClassLoader(urls, javaClass.classLoader)
        val app = loader.loadClass("test.App")

        assertEquals(listOf(true, 1), loader.loadClass("test.TestKt").getMethod("run").invoke(null))
        assertEquals(
            listOf("java.util.concurrent.locks.ReentrantLock", "test.Repo"),
            app.declaredFields.map { it.type.name }.sorted()
        )
        assertEquals(emptyList<String>(), app.declaredMethods.map { it.name }.filter { "lambda" in it })
        val classes = File(result.outputDirectory, "test").list().orEmpty()
        assertEquals(emptyList<String>(), classes.filter { it.startsWith("App$") })
    }

    @Test
    fun `fills the fields of an Application at onCreate`() {
        val result = build(
            """
            import android.app.Application

            object Counter {
                @JvmField
                var created = 0
            }

            class Repo {
                init {
                    Counter.created++
                }
            }

            class App : Application() {
                @Inject
                lateinit var repo: Repo

                fun isSet(): Boolean {
                    return ::repo.isInitialized
                }
            }

            class Custom : Application() {
                @Inject
                lateinit var repo: Repo

                var seen: Repo? = null

                override fun onCreate() {
                    super.onCreate()
                    seen = repo
                }
            }
            """
        )
        val app = load(result, "App")
        val counter = app.javaClass.classLoader.loadClass("test.Counter").getField("created")

        assertEquals(0, counter.get(null))
        assertEquals(false, app.javaClass.getMethod("isSet").invoke(app))

        app.javaClass.getMethod("onCreate").invoke(app)

        assertEquals(1, counter.get(null))
        assertEquals(true, app.javaClass.getMethod("isSet").invoke(app))
        assertSame(app.read("repo"), app.read("repo"))
        assertEquals(1, counter.get(null))

        val custom = load(result, "Custom")
        custom.javaClass.getMethod("onCreate").invoke(custom)

        assertSame(custom.read("repo"), custom.read("seen"))
    }

    @Test
    fun `fills a field of an Application that is read before onCreate`() {
        val result = build(
            """
            import android.app.Application

            class Repo

            class App : Application() {
                @Inject
                lateinit var repo: Repo
            }
            """
        )
        val app = load(result, "App")

        val repo = app.read("repo")
        app.javaClass.getMethod("onCreate").invoke(app)

        assertSame(repo, app.read("repo"))
    }

    @Test
    fun `fills the fields of every class of an Application hierarchy`() {
        val result = build(
            """
            import android.app.Application

            class First

            class Second

            open class Base : Application() {
                @Inject
                lateinit var first: First

                fun hasFirst(): Boolean {
                    return ::first.isInitialized
                }
            }

            class App : Base() {
                @Inject
                lateinit var second: Second

                fun hasSecond(): Boolean {
                    return ::second.isInitialized
                }
            }
            """
        )
        val app = load(result, "App")

        app.javaClass.getMethod("onCreate").invoke(app)

        assertEquals(true, app.javaClass.getMethod("hasFirst").invoke(app))
        assertEquals(true, app.javaClass.getMethod("hasSecond").invoke(app))
    }

    @Test
    fun `reports an Application that cannot override onCreate`() {
        assertError(
            "@Inject in test.App needs to override onCreate(), a superclass made it final.",
            """
            import android.app.Application

            class Repo

            open class Base : Application() {
                final override fun onCreate() {
                }
            }

            class App : Base() {
                @Inject
                lateinit var repo: Repo
            }
            """
        )
    }
}
