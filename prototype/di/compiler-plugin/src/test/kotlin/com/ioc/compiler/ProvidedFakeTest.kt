@file:OptIn(ExperimentalCompilerApi::class)

package com.ioc.compiler

import com.tschuchort.compiletesting.JvmCompilationResult
import com.tschuchort.compiletesting.KotlinCompilation
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.URLClassLoader

private const val MAIN = """
interface Repo {
    fun name(): String
}

class RealRepo : Repo {
    override fun name(): String {
        return "real"
    }
}
"""

private const val SCREEN = """
class Screen {
    @Inject
    lateinit var repo: Repo
}

fun run(): String {
    return Screen().repo.name()
}
"""

private val MAINS = listOf(
    "",
    "\n@Dependency\nfun repo(): Repo {\n    return RealRepo()\n}\n",
    "\n@Dependency\nfun realRepo(): RealRepo {\n    return RealRepo()\n}\n"
)

private const val CLASS = """
class Fake(private val value: String = "built") : Repo {
    override fun name(): String {
        return value
    }
}
"""

private const val OBJECT = """
object Fake : Repo {
    override fun name(): String {
        return "object"
    }
}
"""

private const val CLOSED = """
class Fake private constructor() : Repo {
    override fun name(): String {
        return "closed"
    }

    companion object {
        fun create(): Fake {
            return Fake()
        }
    }
}
"""

class ProvidedFakeTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun library(code: String): JvmCompilationResult {
        return compile(code, folder.newFolder(), graph = false, header = "package library")
    }

    private fun build(
        main: JvmCompilationResult,
        code: String,
        fixtures: JvmCompilationResult? = null
    ): JvmCompilationResult {
        return compile(
            "import library.RealRepo\nimport library.Repo\n" + code + SCREEN,
            folder.newFolder(),
            test = true,
            library = main,
            libraries = listOfNotNull(fixtures)
        )
    }

    private fun run(vararg results: JvmCompilationResult): Any? {
        val urls = results.map { it.outputDirectory.toURI().toURL() }.toTypedArray()
        return URLClassLoader(urls, javaClass.classLoader).loadClass("test.TestKt").getMethod("run").invoke(null)
    }

    private fun errors(result: JvmCompilationResult): List<String> {
        return result.messages.lines().filter { it.startsWith("e: ") }
    }

    @Test
    fun `never falls through to the main implementation`() {
        val fakes = listOf(
            CLASS to "built",
            CLASS + "\n@Dependency\nfun fake() = Fake(\"provided\")\n" to "provided",
            OBJECT + "\n@Dependency\nfun fake() = Fake\n" to "object",
            CLOSED + "\n@Dependency\nfun fake() = Fake.create()\n" to "closed"
        )
        for (extra in MAINS) {
            val main = library(MAIN + extra)
            for ((code, expected) in fakes) {
                val result = build(main, code)

                assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
                assertEquals(extra + code, expected, run(result, main))
            }
            val rejected = build(main, OBJECT)

            assertEquals(
                listOf(
                    "e: test.Fake is an object, it is not taken as an implementation of library.Repo. " +
                        "Requested by Screen.repo. Make it a class or return it from a @Dependency property " +
                        "or function of type library.Repo."
                ),
                errors(rejected)
            )
        }
    }

    @Test
    fun `takes a fake of test fixtures with a provider`() {
        for (extra in MAINS) {
            val main = library(MAIN + extra)
            val fixtures = compile(
                "import library.Repo\n" + OBJECT + "\n@Dependency\nfun fake() = Fake\n",
                folder.newFolder(),
                test = true,
                library = main,
                graph = false,
                header = "package fixtures"
            )

            val result = build(main, "", fixtures)

            assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
            assertEquals(extra, "object", run(result, main, fixtures))
        }
    }

    @Test
    fun `reports two fakes that only their providers can give`() {
        val main = library(MAIN)

        val result = build(
            main,
            """
            object First : Repo {
                override fun name(): String {
                    return "first"
                }
            }

            object Second : Repo {
                override fun name(): String {
                    return "second"
                }
            }

            @Dependency
            fun first() = First

            @Dependency
            fun second() = Second
            """.trimIndent()
        )

        assertEquals(
            listOf(
                "e: Several implementations of library.Repo: test.First, test.Second. Requested by Screen.repo. " +
                    "These classes of the test sources compete to be the fake. " +
                    "Make the helpers private or anonymous, or give all but one a qualifier."
            ),
            errors(result)
        )
    }
}
