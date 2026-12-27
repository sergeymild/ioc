@file:OptIn(ExperimentalCompilerApi::class)

package com.ioc.compiler

import com.tschuchort.compiletesting.KotlinCompilation
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ReportTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val twins = mapOf(
        "first" to """
            class Database

            class Screen {
                @Inject
                lateinit var database: Database
            }
        """,
        "second" to """
            class Database

            class Screen {
                @Inject
                lateinit var database: Database
            }
        """
    )

    @Test
    fun `counts and lists classes with equal short names`() {
        val result = compile(
            """
            interface Repo

            class Api(val error: Database)

            class Database

            class Screen {
                @Inject
                lateinit var api: Api

                @Inject
                lateinit var repo: Repo
            }
            """,
            folder.root,
            true,
            packages = twins
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        assertEquals("4 injections, 4 objects", File(folder.root, "summary.txt").readText())
        assertEquals(
            """
            Api.error -> Database (test)
            first.Screen.database -> Database (first)
            second.Screen.database -> Database (second)
            test.Screen.api -> Api (test)
            test.Screen.repo -> No implementation of test.Repo. Add a class that implements it in a module with the com.ioc.di plugin.
            """.trimIndent(),
            File(folder.root, "report.txt").readText()
        )
        val graph = File(folder.root, "Graph.kt").readText()
        assertTrue(graph, graph.contains("// first.Screen.database\nfun firstDatabase()"))
        assertTrue(graph, graph.contains("// second.Screen.database\nfun secondDatabase()"))
    }

    @Test
    fun `gives every function of the readable graph its own name`() {
        val result = compile(
            """
            interface Repo

            @Qualifier("off")
            class Database : Repo

            class RepoQualifierXY

            class Screen {
                @Inject
                @Qualifier("x.y")
                lateinit var dot: Repo

                @Inject
                @Qualifier("x-y")
                lateinit var dash: Repo

                @Inject
                lateinit var plain: Database

                @Inject
                @Qualifier("off")
                lateinit var off: Repo

                @Inject
                lateinit var real: RepoQualifierXY
            }
            """,
            folder.root,
            true
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        val graph = File(folder.root, "Graph.kt").readText()
        val names = Regex("(?m)^(?:fun|val) (\\w+)").findAll(graph).map { it.groupValues[1] }.toList()
        assertEquals(graph, names.distinct(), names)
        assertEquals(graph, 5, names.size)
    }
}
