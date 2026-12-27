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

        val barrier = CyclicBarrier(8)
        val screens = arrayOfNulls<Any>(8)
        val threads = (0 until 8).map { index ->
            return@map thread {
                barrier.await()
                screens[index] = result.create("Screen")
            }
        }
        threads.forEach { it.join() }

        assertEquals(1, counter.get(null))
        assertEquals(1, screens.map { checkNotNull(it).read("database") }.distinct().size)
    }
}
