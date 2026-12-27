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
import java.util.concurrent.CyclicBarrier
import kotlin.concurrent.thread

private const val COUNTER = """
object Counter {
    @JvmField
    var heavy = 0

    @JvmField
    var part = 0
}

class Part {
    init {
        Counter.part++
    }
}

class Heavy(val part: Part) {
    init {
        Thread.sleep(50)
        Counter.heavy++
    }
}
"""

private const val UNSUPPORTED = " is not supported, Lazy<T> needs a class that the graph creates."

class LazyTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun build(
        code: String,
        test: Boolean = false,
        directory: File = folder.root,
        library: JvmCompilationResult? = null,
        graph: Boolean = true
    ): JvmCompilationResult {
        return compile(code, directory, test, library, graph)
    }

    private fun assertError(expected: String, code: String, test: Boolean = false) {
        val result = build(code, test)

        assertEquals(result.messages, KotlinCompilation.ExitCode.COMPILATION_ERROR, result.exitCode)
        assertEquals(
            result.messages,
            listOf("e: $expected"),
            result.messages.lines().filter { it.startsWith("e: ") }
        )
    }

    private fun JvmCompilationResult.count(name: String): Any {
        return classLoader.loadClass("test.Counter").getField(name).get(null)
    }

    private fun Any.lazy(name: String): Lazy<Any> {
        @Suppress("UNCHECKED_CAST")
        return read(name) as Lazy<Any>
    }

    @Test
    fun `lets two singletons see each other`() {
        val result = build(
            """
            @Singleton
            class Player(val playlist: Playlist)

            @Singleton
            class Playlist(val player: Lazy<Player>)

            class Screen {
                @Inject
                lateinit var player: Player

                @Inject
                lateinit var playlist: Playlist
            }
            """
        )

        val screen = result.create("Screen")

        assertSame(screen.read("playlist"), screen.read("player").read("playlist"))
        assertSame(screen.read("player"), screen.read("playlist").lazy("player").value)
    }

    @Test
    fun `creates nothing behind a Lazy before the first access`() {
        val result = build(
            COUNTER + """
            class Service(val heavy: Lazy<Heavy>)

            class Screen {
                @Inject
                lateinit var service: Service

                @Inject
                lateinit var heavy: Lazy<Heavy>
            }
            """
        )

        val screen = result.create("Screen")

        assertEquals(0, result.count("heavy"))
        assertEquals(0, result.count("part"))

        val value = screen.lazy("heavy").value

        assertSame(value, screen.lazy("heavy").value)
        assertEquals(1, result.count("heavy"))
        assertEquals(1, result.count("part"))
        assertNotSame(value, screen.read("service").lazy("heavy").value)
    }

    @Test
    fun `creates one object for threads that access at once`() {
        val result = build(
            COUNTER + """
            class Screen {
                @Inject
                lateinit var heavy: Lazy<Heavy>
            }
            """
        )
        val heavy = result.create("Screen").lazy("heavy")

        val barrier = CyclicBarrier(16)
        val values = arrayOfNulls<Any>(16)
        val threads = (0 until 16).map { index ->
            return@map thread {
                barrier.await()
                values[index] = heavy.value
            }
        }
        threads.forEach { it.join() }

        assertEquals(1, result.count("heavy"))
        assertEquals(1, values.distinct().size)
    }

    @Test
    fun `shares a singleton between two Lazy places`() {
        val result = build(
            """
            @Singleton
            class Database

            class Screen {
                @Inject
                lateinit var first: Lazy<Database>

                @Inject
                lateinit var second: Lazy<Database>

                @Inject
                lateinit var eager: Database
            }
            """
        )

        val screen = result.create("Screen")

        assertSame(screen.read("eager"), screen.lazy("first").value)
        assertSame(screen.read("eager"), screen.lazy("second").value)
    }

    @Test
    fun `tries again after a failed constructor`() {
        val result = build(
            """
            object Counter {
                @JvmField
                var attempts = 0
            }

            class Database {
                init {
                    if (Counter.attempts++ == 0) error("offline")
                }
            }

            @Singleton
            class Shared {
                init {
                    if (Counter.attempts++ == 2) error("offline")
                }
            }

            class Screen {
                @Inject
                lateinit var database: Lazy<Database>

                @Inject
                lateinit var shared: Lazy<Shared>
            }
            """
        )
        val screen = result.create("Screen")

        for (name in listOf("database", "shared")) {
            val failure = assertThrows(IllegalStateException::class.java) {
                screen.lazy(name).value
            }
            assertEquals("offline", failure.message)
            assertSame(screen.lazy(name).value, screen.lazy(name).value)
        }
        assertEquals(4, result.count("attempts"))
    }

    @Test
    fun `tries a failed singleton again without Lazy`() {
        val result = build(
            """
            object Counter {
                @JvmField
                var attempts = 0
            }

            @Singleton
            class Database {
                init {
                    if (Counter.attempts++ == 0) error("offline")
                }
            }

            class Screen {
                @Inject
                lateinit var database: Database
            }
            """
        )

        val failure = assertThrows(InvocationTargetException::class.java) {
            result.create("Screen")
        }

        assertEquals("offline", failure.cause?.message)
        assertSame(result.create("Screen").read("database"), result.create("Screen").read("database"))
        assertEquals(2, result.count("attempts"))
    }

    @Test(timeout = 60_000)
    fun `lets two threads be inside a pair of singletons at once`() {
        val result = build(
            """
            object Gate {
                @JvmField
                val player = java.util.concurrent.CountDownLatch(1)

                @JvmField
                val playlist = java.util.concurrent.CountDownLatch(1)
            }

            class Slow {
                init {
                    Gate.player.countDown()
                    check(Gate.playlist.await(5, java.util.concurrent.TimeUnit.SECONDS))
                }
            }

            @Singleton
            class Player(val slow: Slow, val playlist: Playlist)

            @Singleton
            class Playlist(val player: Lazy<Player>) {
                init {
                    Gate.playlist.countDown()
                    check(Gate.player.await(5, java.util.concurrent.TimeUnit.SECONDS))
                }
            }

            class First {
                @Inject
                lateinit var player: Player
            }

            class Second {
                @Inject
                lateinit var playlist: Playlist
            }
            """
        )
        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)

        val owners = arrayOfNulls<Any>(2)
        val threads = listOf("First", "Second").mapIndexed { index, name ->
            return@mapIndexed thread(isDaemon = true) {
                val owner = result.create(name)
                if (index == 1) {
                    owner.read("playlist").lazy("player").value
                }
                owners[index] = owner
            }
        }
        threads.forEach { it.join(20_000) }

        assertFalse(threads.any { it.isAlive })
        assertSame(checkNotNull(owners[0]).read("player").read("playlist"), checkNotNull(owners[1]).read("playlist"))
    }

    private fun recursion(name: String): String {
        return "test.$name is requested while it is being created. " +
            "Do not read its Lazy in a constructor or init block."
    }

    private fun assertFails(expected: String, result: JvmCompilationResult, owner: String) {
        val failure = assertThrows(InvocationTargetException::class.java) {
            result.create(owner)
        }

        assertTrue(failure.cause.toString(), failure.cause is IllegalStateException)
        assertEquals(expected, failure.cause?.message)
    }

    @Test
    fun `refuses to read a Lazy of a singleton cycle in a constructor from both ends`() {
        val result = build(
            """
            @Singleton
            class Player(val playlist: Playlist)

            @Singleton
            class Playlist(player: Lazy<Player>) {
                val first = player.value
            }

            class First {
                @Inject
                lateinit var player: Player
            }

            class Second {
                @Inject
                lateinit var playlist: Playlist
            }
            """
        )

        repeat(2) {
            assertFails(recursion("Player"), result, "First")
            assertFails(recursion("Playlist"), result, "Second")
        }
    }

    @Test
    fun `never creates a second singleton when a constructor reads its Lazy once`() {
        val result = build(
            """
            object Counter {
                @JvmField
                var read = false
            }

            @Singleton
            class Player(val playlist: Playlist)

            @Singleton
            class Playlist(player: Lazy<Player>) {
                init {
                    if (!Counter.read) {
                        Counter.read = true
                        player.value
                    }
                }
            }

            class Screen {
                @Inject
                lateinit var player: Player

                @Inject
                lateinit var playlist: Playlist
            }
            """
        )

        assertFails(recursion("Player"), result, "Screen")
        val screen = result.create("Screen")

        assertSame(screen.read("playlist"), screen.read("player").read("playlist"))
    }

    @Test
    fun `overflows when a constructor inside a cycle without singletons reads its Lazy`() {
        val result = build(
            """
            class Player(val playlist: Playlist)

            class Playlist(player: Lazy<Player>) {
                val first = player.value
            }

            class Screen {
                @Inject
                lateinit var player: Player
            }
            """
        )

        val failure = assertThrows(InvocationTargetException::class.java) {
            result.create("Screen")
        }

        assertTrue(failure.cause.toString(), failure.cause is StackOverflowError)
    }

    @Test
    fun `throws on access for a missing platform interface behind a Lazy in a test`() {
        val result = build(
            """
            class Screen {
                @Inject
                lateinit var executor: Lazy<java.util.concurrent.Executor>
            }
            """,
            true
        )

        val executor = result.create("Screen").lazy("executor")

        val failure = assertThrows(IllegalStateException::class.java) {
            executor.value
        }
        assertEquals(
            "No implementation of java.util.concurrent.Executor. Add a class that implements it in a module with the com.ioc.di plugin.",
            failure.message
        )
    }

    @Test
    fun `reports a missing platform abstract class behind a Lazy`() {
        assertError(
            "No implementation of java.util.TimerTask. Requested by Screen.task. " +
                "Add a class that implements it in a module with the com.ioc.di plugin.",
            """
            class Screen {
                @Inject
                lateinit var task: Lazy<java.util.TimerTask>
            }
            """
        )
    }

    @Test
    fun `lists other qualifiers of a platform interface behind a Lazy`() {
        assertError(
            "No implementation of java.util.concurrent.Executor. Requested by Screen.executor. " +
                "Implementations with other qualifiers: @Qualifier(\"pool\") test.Pool.",
            """
            @Qualifier("pool")
            class Pool : java.util.concurrent.Executor {
                override fun execute(command: Runnable) {
                }
            }

            class Screen {
                @Inject
                lateinit var executor: Lazy<java.util.concurrent.Executor>
            }
            """
        )
    }

    @Test
    fun `reports a Lazy of a class requested in two ways once`() {
        val result = build(
            """
            interface Repo

            interface Missing

            class Impl(val missing: Missing, val url: Lazy<String>) : Repo

            class Screen {
                @Inject
                lateinit var impl: Impl

                @Inject
                lateinit var repo: Repo
            }
            """
        )

        assertEquals(
            result.messages,
            listOf(
                "e: No implementation of test.Missing. Requested by Screen.impl -> Impl.missing. " +
                    "Add a class that implements it in a module with the com.ioc.di plugin.",
                "e: kotlin.Lazy<kotlin.String>$UNSUPPORTED Requested by Screen.impl -> Impl.url."
            ),
            result.messages.lines().filter { it.startsWith("e: ") }
        )
    }

    @Test
    fun `keeps the qualifier of the place`() {
        val result = build(
            """
            interface Repo

            @Qualifier("online")
            class Online : Repo

            @Qualifier("offline")
            class Offline : Repo

            class Service(@Qualifier("offline") val repo: Lazy<Repo>)

            class Screen {
                @Inject
                @Qualifier("online")
                lateinit var repo: Lazy<Repo>

                @Inject
                lateinit var service: Service
            }
            """
        )

        val screen = result.create("Screen")

        assertEquals("test.Online", screen.lazy("repo").value.javaClass.name)
        assertEquals("test.Offline", screen.read("service").lazy("repo").value.javaClass.name)
    }

    @Test
    fun `builds Lazy places of a library module, also with a fake`() {
        val library = build(
            """
            interface Repo

            class RealRepo : Repo

            open class Base {
                @Inject
                lateinit var repo: Lazy<Repo>
            }

            class Service(val repo: Lazy<Repo>)

            class Screen : Base() {
                @Inject
                lateinit var service: Service
            }
            """,
            directory = folder.newFolder("library"),
            graph = false
        )
        assertEquals(library.messages, KotlinCompilation.ExitCode.OK, library.exitCode)

        for ((test, expected) in listOf(false to "test.RealRepo", true to "test.FakeRepo")) {
            val fake = if (test) "class FakeRepo : Repo" else "class App"
            val app = compile(fake, folder.newFolder(expected), test, library, name = "App.kt")
            assertEquals(app.messages, KotlinCompilation.ExitCode.OK, app.exitCode)
            val classes = listOf(app, library).map { it.outputDirectory.toURI().toURL() }
            val screen = URLClassLoader(classes.toTypedArray(), javaClass.classLoader)
                .loadClass("test.Screen")
                .getDeclaredConstructor()
                .newInstance()

            assertEquals(expected, screen.lazy("repo").value.javaClass.name)
            assertEquals(expected, screen.read("service").lazy("repo").value.javaClass.name)
        }
    }

    @Test
    fun `reports a missing implementation behind a Lazy`() {
        assertError(
            "No implementation of test.Repo. Requested by Screen.service -> Service.repo -> Sync.repo. " +
                "Add a class that implements it in a module with the com.ioc.di plugin.",
            """
            interface Repo

            class Sync(val repo: Repo)

            class Service(val repo: Lazy<Sync>)

            class Screen {
                @Inject
                lateinit var service: Service
            }
            """
        )
    }

    @Test
    fun `throws on access for a missing implementation behind a Lazy in a test`() {
        val result = build(
            """
            interface Repo

            class Screen {
                @Inject
                lateinit var repo: Lazy<Repo>
            }
            """,
            true
        )

        val repo = result.create("Screen").lazy("repo")

        repeat(2) {
            val failure = assertThrows(IllegalStateException::class.java) {
                repo.value
            }
            assertEquals("No implementation of test.Repo. Add a class that implements it in a module with the com.ioc.di plugin.", failure.message)
        }
        val graph = File(folder.root, "Graph.kt").readText()
        assertTrue(graph, graph.contains("fun repo(): Repo = error("))
    }

    @Test
    fun `refuses a Lazy of a Lazy`() {
        assertError(
            "kotlin.Lazy<kotlin.Lazy<test.Database>>$UNSUPPORTED Requested by Screen.database.",
            """
            class Database

            class Screen {
                @Inject
                lateinit var database: Lazy<Lazy<Database>>
            }
            """
        )
    }

    @Test
    fun `refuses a Lazy of a generic type in a constructor`() {
        assertError(
            "kotlin.Lazy<kotlin.collections.List<test.Database>>$UNSUPPORTED " +
                "Requested by Screen.service -> Service.databases.",
            """
            class Database

            class Service(val databases: Lazy<List<Database>>)

            class Screen {
                @Inject
                lateinit var service: Service
            }
            """
        )
    }

    @Test
    fun `refuses a Lazy of a star`() {
        assertError(
            "kotlin.Lazy<*>$UNSUPPORTED Requested by Screen.service -> Service.any.",
            """
            class Service(val any: Lazy<*>)

            class Screen {
                @Inject
                lateinit var service: Service
            }
            """
        )
    }

    @Test
    fun `refuses a Lazy of a String also in a test`() {
        assertError(
            "kotlin.Lazy<kotlin.String>$UNSUPPORTED Requested by Screen.url.",
            """
            class Screen {
                @Inject
                lateinit var url: Lazy<String>
            }
            """,
            true
        )
    }

    @Test
    fun `refuses a Lazy of a platform enum also in a test`() {
        assertError(
            "kotlin.Lazy<java.util.concurrent.TimeUnit>$UNSUPPORTED Requested by Screen.unit.",
            """
            class Screen {
                @Inject
                lateinit var unit: Lazy<java.util.concurrent.TimeUnit>
            }
            """,
            true
        )
    }

    @Test
    fun `marks Lazy places in the report and the readable graph`() {
        val result = build(
            """
            interface Repo

            class RepoImpl : Repo

            @Singleton
            class Player(val playlist: Playlist)

            class Playlist(val player: Lazy<Player>)

            class Screen {
                @Inject
                lateinit var playlist: Playlist

                @Inject
                lateinit var repo: Lazy<Repo>
            }
            """
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        assertEquals("4 injections, 3 objects", File(folder.root, "summary.txt").readText())
        assertEquals(
            """
            Player.playlist -> Playlist (test)
            Playlist.player -> lazy Player (test)
            Screen.playlist -> Playlist (test)
            Screen.repo -> lazy RepoImpl (test)
            """.trimIndent(),
            File(folder.root, "report.txt").readText()
        )
        val graph = File(folder.root, "Graph.kt").readText()
        assertTrue(graph, graph.contains("Playlist(player = lazy { player })"))
        assertTrue(graph, graph.contains("fun repoImpl(): Repo = RepoImpl()"))
    }

    @Test
    fun `shows a lazy function and a lazy field in the readable graph`() {
        val result = build(
            """
            class Player

            class Playlist(val player: Lazy<Player>) {
                @Inject
                lateinit var other: Lazy<Player>
            }

            class Screen {
                @Inject
                lateinit var playlist: Playlist
            }
            """
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        val graph = File(folder.root, "Graph.kt").readText()
        assertTrue(
            graph,
            graph.contains("Playlist(player = lazy { player() }).also { it.other = lazy { player() } }")
        )
    }
}
