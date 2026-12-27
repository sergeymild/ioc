@file:OptIn(ExperimentalCompilerApi::class)

package com.ioc.compiler

import com.tschuchort.compiletesting.JvmCompilationResult
import com.tschuchort.compiletesting.KotlinCompilation
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OnlyClassTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun JvmCompilationResult.run(): Any? {
        assertEquals(messages, KotlinCompilation.ExitCode.OK, exitCode)
        return classLoader.loadClass("test.TestKt").getMethod("run").invoke(null)
    }

    @Test
    fun `gives an interface the object of the provider of its only class`() {
        val result = compile(
            """
            interface Refresher

            @Singleton
            class Glance : Refresher

            @Dependency
            @Singleton
            fun glance(): Glance {
                return Glance()
            }

            class Screen {
                @Inject
                lateinit var refresher: Refresher

                @Inject
                lateinit var concrete: Glance

                @Inject
                lateinit var later: Lazy<Refresher>
            }

            fun run(): List<Any> {
                val screen = Screen()
                return listOf(screen.concrete === screen.refresher, screen.later.value === screen.refresher)
            }
            """,
            folder.root
        )

        assertEquals(listOf(true, true), result.run())
        assertEquals(
            "Screen.concrete -> glance() (test)\n" +
                "Screen.later -> lazy glance() (test)\n" +
                "Screen.refresher -> glance() (test)",
            java.io.File(result.outputDirectory.parentFile, "report.txt").readText()
        )
    }

    @Test
    fun `takes the provider of a qualified class and of a qualified subclass of an open class`() {
        val result = compile(
            """
            @Qualifier
            annotation class Fast

            interface Engine

            @Fast
            class Turbo(val name: String) : Engine

            open class Player

            @Fast
            class FastPlayer(val name: String) : Player()

            @Dependency
            @Fast
            fun turbo(): Turbo {
                return Turbo("provided")
            }

            @Dependency
            @Fast
            fun fastPlayer(): FastPlayer {
                return FastPlayer("provided")
            }

            class Screen {
                @Inject
                @Fast
                lateinit var engine: Engine

                @Inject
                @Fast
                lateinit var player: Player
            }

            fun run(): List<Any> {
                val screen = Screen()
                return listOf((screen.engine as Turbo).name, (screen.player as FastPlayer).name)
            }
            """,
            folder.root
        )

        assertEquals(listOf("provided", "provided"), result.run())
        assertEquals(
            "Screen.engine -> @Fast turbo() (test)\nScreen.player -> @Fast fastPlayer() (test)",
            java.io.File(result.outputDirectory.parentFile, "report.txt").readText()
        )
    }

    @Test
    fun `takes the provider of an only class that the graph cannot construct`() {
        val result = compile(
            """
            interface Named

            class Parameters(val name: String) : Named

            interface Hidden

            class Closed private constructor() : Hidden {
                companion object {
                    fun create(): Closed {
                        return Closed()
                    }
                }
            }

            interface Single

            object Only : Single

            @Dependency
            fun parameters(): Parameters {
                return Parameters("provided")
            }

            @Dependency
            fun closed(): Closed {
                return Closed.create()
            }

            @Dependency
            fun only(): Only {
                return Only
            }

            class Model(val named: Named, val hidden: Hidden? = null)

            class Screen {
                @Inject
                lateinit var model: Model

                @Inject
                lateinit var single: Single
            }

            fun run(): List<Any> {
                val screen = Screen()
                return listOf(
                    (screen.model.named as Parameters).name,
                    screen.model.hidden is Closed,
                    screen.single === Only
                )
            }
            """,
            folder.root
        )

        assertEquals(listOf("provided", true, true), result.run())
    }

    @Test
    fun `takes the provider of a class of another module`() {
        val library = compile(
            """
            interface Refresher

            class Glance(val name: String) : Refresher
            """,
            folder.newFolder(),
            graph = false,
            header = "package library"
        )
        val result = compile(
            """
            import library.Glance
            import library.Refresher

            @Dependency
            fun glance(): Glance {
                return Glance("provided")
            }

            class Screen {
                @Inject
                lateinit var refresher: Refresher
            }

            fun run(): String {
                return (Screen().refresher as Glance).name
            }
            """,
            folder.newFolder(),
            library = library
        )

        assertEquals(KotlinCompilation.ExitCode.OK, result.exitCode)
        val urls = arrayOf(result.outputDirectory.toURI().toURL(), library.outputDirectory.toURI().toURL())
        val loader = java.net.URLClassLoader(urls, javaClass.classLoader)
        assertEquals("provided", loader.loadClass("test.TestKt").getMethod("run").invoke(null))
    }

    @Test
    fun `takes a fake provider of the only class in a test graph`() {
        val library = compile(
            """
            interface Refresher

            open class Glance(val name: String) : Refresher {
                constructor() : this("main")
            }
            """,
            folder.newFolder(),
            graph = false,
            header = "package library"
        )
        val result = compile(
            """
            import library.Glance
            import library.Refresher

            @Dependency
            @Singleton
            fun fakeGlance(): Glance {
                return Glance("fake")
            }

            class Screen {
                @Inject
                lateinit var refresher: Refresher

                @Inject
                lateinit var concrete: Glance
            }

            fun run(): List<Any> {
                val screen = Screen()
                return listOf((screen.refresher as Glance).name, screen.refresher === screen.concrete)
            }
            """,
            folder.newFolder(),
            test = true,
            library = library
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        val urls = arrayOf(result.outputDirectory.toURI().toURL(), library.outputDirectory.toURI().toURL())
        val loader = java.net.URLClassLoader(urls, javaClass.classLoader)
        assertEquals(listOf("fake", true), loader.loadClass("test.TestKt").getMethod("run").invoke(null))
    }

    @Test
    fun `reports what the only class misses at the interface and a cycle through its provider`() {
        val result = compile(
            """
            interface Refresher

            class Glance(val name: String) : Refresher

            class Screen {
                @Inject
                lateinit var refresher: Refresher
            }
            """,
            folder.newFolder()
        )
        val cycle = compile(
            """
            interface Refresher

            class Glance : Refresher

            @Dependency
            fun glance(wrapped: Refresher): Glance {
                return Glance()
            }

            class Screen {
                @Inject
                lateinit var refresher: Refresher
            }
            """,
            folder.newFolder()
        )

        assertEquals(
            listOf("e: Cannot build kotlin.String. Requested by Screen.refresher -> Glance.name."),
            result.messages.lines().filter { it.startsWith("e: ") }
        )
        assertEquals(
            listOf(
                "e: Dependency cycle: test.glance() -> test.glance(). " +
                    "Requested by Screen.refresher -> glance.wrapped. " +
                    "Use Lazy<...> on one of these dependencies to break the cycle."
            ),
            cycle.messages.lines().filter { it.startsWith("e: ") }
        )
    }
}
