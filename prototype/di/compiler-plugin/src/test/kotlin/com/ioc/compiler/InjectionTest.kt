@file:OptIn(ExperimentalCompilerApi::class)

package com.ioc.compiler

import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.CyclicBarrier
import kotlin.concurrent.thread
import java.io.File
import java.lang.reflect.Modifier
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotNull
import com.tschuchort.compiletesting.KotlinCompilation

class InjectionTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `builds implementations and concrete classes recursively`() {
        val result = compile(
            """
            interface Repo

            class Url

            class Database(val url: Url)

            class RepoImpl(val db: Database) : Repo

            class Screen {
                @Inject
                lateinit var repo: Repo

                @Inject
                lateinit var database: Database
            }
            """,
            folder.root
        )

        val screen = result.create("Screen")

        assertEquals("test.RepoImpl", screen.read("repo").javaClass.name)
        assertEquals("test.Url", screen.read("repo").read("db").read("url").javaClass.name)
        assertNotSame(screen.read("database"), screen.read("repo").read("db"))
    }

    @Test
    fun `finds an implementation through a base class`() {
        val result = compile(
            """
            interface Repo

            abstract class Base : Repo

            class RepoImpl : Base()

            class Screen {
                @Inject
                lateinit var repo: Repo
            }
            """,
            folder.root
        )

        assertEquals("test.RepoImpl", result.create("Screen").read("repo").javaClass.name)
    }

    @Test
    fun `prefers an exact provider over its subclasses`() {
        val result = compile(
            """
            open class Store

            class CachedStore : Store()

            class Screen {
                @Inject
                lateinit var store: Store

                @Inject
                lateinit var cached: CachedStore
            }
            """,
            folder.root
        )

        val screen = result.create("Screen")

        assertEquals("test.Store", screen.read("store").javaClass.name)
        assertEquals("test.CachedStore", screen.read("cached").javaClass.name)
    }

    @Test
    fun `fills fields before later initializers`() {
        val result = compile(
            """
            class Database

            class Screen {
                val early: String = database.javaClass.name

                @Inject
                lateinit var database: Database
            }
            """,
            folder.root
        )

        assertEquals("test.Database", result.create("Screen").read("early"))
    }

    @Test
    fun `creates a new instance for every injection`() {
        val result = compile(
            """
            class Database

            class Screen {
                @Inject
                lateinit var first: Database

                @Inject
                lateinit var second: Database
            }
            """,
            folder.root
        )

        val screen = result.create("Screen")

        assertNotSame(screen.read("first"), screen.read("second"))
    }

    @Test
    fun `shares a singleton between the interface and the class`() {
        val result = compile(
            """
            interface Repo

            @Singleton
            class RepoImpl : Repo

            class Screen {
                @Inject
                lateinit var first: Repo

                @Inject
                lateinit var second: RepoImpl
            }
            """,
            folder.root
        )

        val screen = result.create("Screen")

        assertSame(screen.read("first"), screen.read("second"))
        assertSame(screen.read("first"), result.create("Screen").read("first"))
    }

    @Test
    fun `creates a singleton lazily and once across threads`() {
        val result = compile(
            """
            object Counter {
                @JvmField
                var created = 0
            }

            @Singleton
            class Database {
                init {
                    Thread.sleep(50)
                    Counter.created++
                }
            }

            class Screen {
                @Inject
                lateinit var database: Database
            }

            class Other
            """,
            folder.root
        )
        result.create("Other")
        val counter = result.classLoader.loadClass("test.Counter").getField("created")
        assertEquals(0, counter.get(null))

        val barrier = CyclicBarrier(16)
        val screens = arrayOfNulls<Any>(16)
        val threads = (0 until 16).map { index ->
            return@map thread {
                barrier.await()
                screens[index] = result.create("Screen")
            }
        }
        threads.forEach { it.join() }

        assertEquals(1, counter.get(null))
        assertEquals(1, screens.map { checkNotNull(it).read("database") }.distinct().size)
    }

    @Test
    fun `creates a singleton again on another thread after its constructor threw`() {
        val result = compile(
            """
            object Counter {
                @JvmField
                var created = 0
            }

            @Singleton
            class Database {
                init {
                    Counter.created++
                    check(Counter.created > 1) { "first" }
                }
            }

            class Screen {
                @Inject
                lateinit var database: Database
            }

            fun run(): List<Any?> {
                val failure = runCatching { Screen().database }.exceptionOrNull()?.message
                var database: Database? = null
                val reader = kotlin.concurrent.thread(isDaemon = true) { database = Screen().database }
                reader.join(5000)
                return listOf(failure, reader.isAlive, database != null, Counter.created)
            }
            """,
            folder.root
        )
        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        val run = result.classLoader.loadClass("test.TestKt").getMethod("run")

        assertEquals(listOf("first", false, true, 2), run.invoke(null))
    }

    @Test
    fun `keeps a singleton in a field of the graph without a class or a lambda`() {
        val result = compile(
            """
            @Singleton
            class Database

            @Singleton
            class Repo(val database: Database)

            class Screen {
                @Inject
                lateinit var repo: Repo
            }
            """,
            folder.root
        )
        result.create("Screen")

        val graph = result.classLoader.loadClass("com.ioc.generated.Graph")

        assertEquals(listOf("Graph.class"), File(result.outputDirectory, "com/ioc/generated").list()?.toList())
        assertEquals(
            listOf("com.ioc.SingletonLocks", "test.Database", "test.Repo"),
            graph.declaredFields.map { it.type.name }.sorted()
        )
        assertTrue(graph.declaredFields.all { Modifier.isPrivate(it.modifiers) && Modifier.isStatic(it.modifiers) })
        assertEquals(
            listOf("test.Database", "test.Repo"),
            graph.declaredFields.filter { Modifier.isVolatile(it.modifiers) }.map { it.type.name }.sorted()
        )
        assertEquals(emptyList<String>(), graph.declaredMethods.map { it.name }.filter { "lambda" in it })
    }

    @Test(timeout = 60_000)
    fun `creates a singleton while another one is slow to create`() {
        val result = compile(
            """
            object Gate {
                @JvmField
                val entered = java.util.concurrent.CountDownLatch(1)

                @JvmField
                val release = java.util.concurrent.CountDownLatch(1)
            }

            @Singleton
            class Slow {
                init {
                    Gate.entered.countDown()
                    check(Gate.release.await(10, java.util.concurrent.TimeUnit.SECONDS))
                }
            }

            @Singleton
            class Fast

            class First {
                @Inject
                lateinit var slow: Slow
            }

            class Second {
                @Inject
                lateinit var fast: Fast
            }
            """,
            folder.root
        )
        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        val gate = result.classLoader.loadClass("test.Gate")
        val entered = gate.getField("entered").get(null) as CountDownLatch
        val release = gate.getField("release").get(null) as CountDownLatch
        var slow: Any? = null
        val background = thread(isDaemon = true) {
            slow = result.create("First")
        }
        assertTrue(entered.await(20, TimeUnit.SECONDS))

        result.create("Second")

        assertTrue(background.isAlive)
        release.countDown()
        background.join(20_000)
        assertNotNull(slow)
    }

    @Test
    fun `keeps a singleton for each qualified provider of one type`() {
        val result = compile(
            """
            object Counter {
                @JvmField
                var created = 0
            }

            class Client

            @Dependency
            @Singleton
            @Qualifier("online")
            fun online(): Client {
                Counter.created++
                return Client()
            }

            @Dependency
            @Singleton
            @Qualifier("offline")
            fun offline(): Client {
                Counter.created++
                return Client()
            }

            class Screen {
                @Inject
                @Qualifier("online")
                lateinit var online: Client

                @Inject
                @Qualifier("offline")
                lateinit var offline: Client
            }
            """,
            folder.root
        )

        val first = result.create("Screen")
        val second = result.create("Screen")

        assertNotSame(first.read("online"), first.read("offline"))
        assertSame(first.read("online"), second.read("online"))
        assertSame(first.read("offline"), second.read("offline"))
        assertEquals(2, result.classLoader.loadClass("test.Counter").getField("created").get(null))
    }
}
