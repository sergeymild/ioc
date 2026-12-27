@file:OptIn(ExperimentalCompilerApi::class)

package com.ioc.compiler

import com.tschuchort.compiletesting.KotlinCompilation
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val UNBUILDABLE =
    "Cannot build test.Api, it has no public or internal primary constructor. Requested by Screen.api."

class ErrorTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun assertError(expected: String, code: String) {
        val result = compile(code, folder.root)

        assertEquals(result.messages, KotlinCompilation.ExitCode.COMPILATION_ERROR, result.exitCode)
        assertTrue(result.messages, result.messages.contains(expected))
    }

    @Test
    fun `reports a missing implementation`() {
        assertError(
            "No implementation of test.Repo. Requested by Screen.repo -> Service.repo. " +
                "Add a class that implements it in a module with the com.ioc.di plugin.",
            """
            interface Repo

            class Service(val repo: Repo)

            class Screen {
                @Inject
                lateinit var repo: Service
            }
            """
        )
    }

    @Test
    fun `reports two implementations`() {
        assertError(
            "Several implementations of test.Repo: test.First, test.Second. Requested by Screen.repo.",
            """
            interface Repo

            class Second : Repo

            class First : Repo

            class Screen {
                @Inject
                lateinit var repo: Repo
            }
            """
        )
    }

    @Test
    fun `reports a constructor cycle`() {
        assertError(
            "Dependency cycle: test.First -> test.Second -> test.First. " +
                "Requested by Screen.first -> First.second -> Second.first.",
            """
            class First(val second: Second)

            class Second(val first: First)

            class Screen {
                @Inject
                lateinit var first: First
            }
            """
        )
    }

    @Test
    fun `reports a cycle through injected fields`() {
        assertError(
            "Dependency cycle: test.Second -> test.First -> test.Second. " +
                "Requested by First.second -> Second.first -> First.second.",
            """
            class First {
                @Inject
                lateinit var second: Second
            }

            class Second {
                @Inject
                lateinit var first: First
            }
            """
        )
    }

    @Test
    fun `reports a cycle through inherited injected fields`() {
        assertError(
            "Dependency cycle: test.First -> test.Second -> test.First. " +
                "Requested by Base.first -> First.second -> Second.first.",
            """
            open class Base {
                @Inject
                lateinit var first: First
            }

            class First(val second: Second)

            class Second : Base()
            """
        )
    }

    @Test
    fun `reports a provider with a protected constructor`() {
        assertError(
            UNBUILDABLE,
            """
            open class Api protected constructor()

            class Screen {
                @Inject
                lateinit var api: Api
            }
            """
        )
    }

    @Test
    fun `reports a protected constructor`() {
        assertError(
            UNBUILDABLE,
            """
            open class Api protected constructor()

            class Screen {
                @Inject
                lateinit var api: Api
            }
            """
        )
    }

    @Test
    fun `reports a String parameter`() {
        assertError(
            "Cannot build kotlin.String. Requested by Screen.api -> Api.url.",
            """
            class Api(val url: String)

            class Screen {
                @Inject
                lateinit var api: Api
            }
            """
        )
    }

    @Test
    fun `reports a primitive parameter`() {
        assertError(
            "Cannot build kotlin.Int. Requested by Screen.api -> Api.port.",
            """
            class Api(val port: Int)

            class Screen {
                @Inject
                lateinit var api: Api
            }
            """
        )
    }

    @Test
    fun `reports a generic parameter`() {
        assertError(
            "Cannot build kotlin.collections.List<kotlin.String>. Requested by Screen.api -> Api.hosts.",
            """
            class Api(val hosts: List<String>)

            class Screen {
                @Inject
                lateinit var api: Api
            }
            """
        )
    }

    @Test
    fun `refuses Dependency on a class`() {
        assertError("This annotation is not applicable to target 'class'.", "@Dependency\nclass Repo")
    }

    @Test
    fun `reports Inject without lateinit`() {
        assertError(
            "@Inject needs a lateinit var in a class: database.",
            """
            class Database

            class Screen {
                @Inject
                var database: Database? = null
            }
            """
        )
    }

    @Test
    fun `reports Inject in a local class`() {
        assertError(
            "@Inject is not supported in the local class Screen.",
            """
            class Database

            fun show() {
                class Screen {
                    @Inject
                    lateinit var database: Database
                }
            }
            """
        )
    }
}
