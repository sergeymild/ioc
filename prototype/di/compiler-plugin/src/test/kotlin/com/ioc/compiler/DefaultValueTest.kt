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

class DefaultValueTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun build(
        code: String,
        test: Boolean = false,
        library: JvmCompilationResult? = null
    ): JvmCompilationResult {
        return compile(code, folder.newFolder(), test, library)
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

    private fun screen(result: JvmCompilationResult): Any {
        return result.create("Screen").read("subject")
    }

    private fun report(result: JvmCompilationResult, name: String): String {
        return File(result.outputDirectory.parentFile, name).readText()
    }

    @Test
    fun `takes the default of types the graph does not support`() {
        val result = build(
            """
            class Formatter(
                val prefix: String = "money",
                val digits: Int = 2,
                val locale: () -> java.util.Locale = { java.util.Locale.ROOT },
                val names: List<String> = listOf("a"),
                val zone: java.util.TimeZone = java.util.TimeZone.getTimeZone("UTC"),
                val later: Lazy<String> = lazyOf("lazy")
            )

            class Screen {
                @Inject
                lateinit var subject: Formatter
            }
            """
        )

        val formatter = screen(result)

        assertEquals("money", formatter.read("prefix"))
        assertEquals(2, formatter.read("digits"))
        assertEquals(listOf("a"), formatter.read("names"))
        assertEquals("lazy", (formatter.read("later") as Lazy<*>).value)
        assertEquals(
            """
            Formatter.digits -> default
            Formatter.later -> default
            Formatter.locale -> default
            Formatter.names -> default
            Formatter.prefix -> default
            Formatter.zone -> default
            Screen.subject -> Formatter (test)
            """.trimIndent(),
            report(result, "report.txt")
        )
        assertEquals("1 injections, 1 objects", report(result, "summary.txt"))
        assertEquals(
            """
            // Screen.subject
            // default: prefix, digits, locale, names, zone, later
            fun formatter(): Formatter = Formatter()

            """.trimIndent(),
            report(result, "Graph.kt")
        )
    }

    @Test
    fun `takes what the graph has over the default`() {
        val result = build(
            """
            interface Clock

            class SystemClock : Clock

            object FixedClock : Clock

            class Database

            class Settings(
                val clock: Clock = FixedClock,
                val database: Database? = null,
                @Qualifier("url") val url: String = "default",
                val later: Lazy<Clock> = lazyOf(FixedClock)
            )

            @Dependency
            @Qualifier("url")
            val url = "provided"

            class Screen {
                @Inject
                lateinit var subject: Settings
            }
            """
        )

        val settings = screen(result)

        assertEquals("test.SystemClock", settings.read("clock").javaClass.name)
        assertEquals("test.Database", settings.read("database").javaClass.name)
        assertEquals("provided", settings.read("url"))
        assertEquals("test.SystemClock", (settings.read("later") as Lazy<*>).value?.javaClass?.name)
    }

    @Test
    fun `takes the default when nothing can be taken`() {
        val result = build(
            """
            interface Clock

            object FixedClock : Clock

            enum class Mode { A, B }

            interface Logger

            class Settings(
                val clock: Clock = FixedClock,
                val mode: Mode = Mode.B,
                @Qualifier("other") val logger: Logger? = null,
                val later: Lazy<Logger>? = null
            )

            class Screen {
                @Inject
                lateinit var subject: Settings
            }
            """
        )

        val settings = screen(result)

        assertEquals("test.FixedClock", settings.read("clock").javaClass.name)
        assertEquals("B", settings.read("mode").toString())
        assertEquals(
            """
            Screen.subject -> Settings (test)
            Settings.clock -> default
            Settings.later -> default
            Settings.logger -> default
            Settings.mode -> default
            """.trimIndent(),
            report(result, "report.txt")
        )
    }

    @Test
    fun `gives providers their defaults`() {
        val result = build(
            """
            class Database

            class Store(val name: String, val database: Database)

            @Dependency
            fun store(name: String = "settings", database: Database = error("unused")): Store {
                return Store(name, database)
            }

            class Screen {
                @Inject
                lateinit var subject: Store
            }
            """
        )

        val store = screen(result)

        assertEquals("settings", store.read("name"))
        assertEquals("test.Database", store.read("database").javaClass.name)
    }

    @Test
    fun `takes the defaults of a library`() {
        val library = compile(
            """
            class Formatter(val prefix: String = "money", val symbol: () -> String = { "$" })

            class Title(val text: String)

            @Dependency
            fun title(formatter: Formatter, text: String = formatter.prefix): Title {
                return Title(text)
            }
            """,
            folder.newFolder("library"),
            graph = false,
            name = "Library.kt",
            header = "package library"
        )
        val result = build(
            """
            class Screen {
                @Inject
                lateinit var subject: library.Formatter

                @Inject
                lateinit var title: library.Title

                @Inject
                lateinit var label: Label
            }

            class Label(val text: String)

            @Dependency
            fun label(formatter: library.Formatter, suffix: String = "!"): Label {
                return Label(formatter.prefix + suffix)
            }
            """,
            library = library
        )
        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        val urls = arrayOf(result.outputDirectory.toURI().toURL(), library.outputDirectory.toURI().toURL())
        val loader = URLClassLoader(urls, javaClass.classLoader)

        val screen = loader.loadClass("test.Screen").getDeclaredConstructor().newInstance()

        assertEquals("money", screen.read("subject").read("prefix"))
        assertEquals("money", screen.read("title").read("text"))
        assertEquals("money!", screen.read("label").read("text"))
    }

    @Test
    fun `lets fakes win over a default and keeps it without one`() {
        val result = build(
            """
            interface Clock

            private object FixedClock : Clock

            class FakeClock : Clock

            interface Logger

            class Required(val logger: Logger)

            class Settings(val clock: Clock = fixed(), val logger: Logger? = null)

            fun fixed(): Clock {
                return FixedClock
            }

            class Screen {
                @Inject
                lateinit var subject: Settings
            }

            class Other {
                @Inject
                lateinit var required: Required
            }
            """,
            test = true
        )

        val settings = screen(result)

        assertEquals("test.FakeClock", settings.read("clock").javaClass.name)
        assertEquals(null, settings.javaClass.getMethod("getLogger").invoke(settings))
    }

    @Test
    fun `reports several implementations despite a default`() {
        assertError(
            "Several implementations of test.Clock: test.A, test.B. Requested by Screen.settings -> Settings.clock. " +
                "Give all but one a qualifier.",
            """
            interface Clock

            class A : Clock

            class B : Clock

            class Settings(val clock: Clock = A())

            class Screen {
                @Inject
                lateinit var settings: Settings
            }
            """
        )
    }

    @Test
    fun `reports a missing dependency further down despite a default`() {
        assertError(
            "Cannot build kotlin.String. Requested by Screen.settings -> Settings.database -> Database.name.",
            """
            class Database(val name: String)

            class Settings(val database: Database = Database("x"))

            class Screen {
                @Inject
                lateinit var settings: Settings
            }
            """
        )
    }

    @Test
    fun `reports a cycle despite a default`() {
        assertError(
            "Dependency cycle: test.A -> test.B -> test.A. Requested by Screen.a -> A.b -> B.a. " +
                "Use Lazy<...> on one of these dependencies to break the cycle.",
            """
            class A(val b: B? = null)

            class B(val a: A)

            class Screen {
                @Inject
                lateinit var a: A
            }
            """
        )
    }

    @Test
    fun `reports two qualifiers despite a default`() {
        assertError(
            "Several qualifiers on Settings.url: @Online, @Qualifier(\"a\").",
            """
            @Qualifier
            annotation class Online

            class Settings(@Online @Qualifier("a") val url: String = "x")

            class Screen {
                @Inject
                lateinit var settings: Settings
            }
            """
        )
    }
}
