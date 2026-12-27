@file:OptIn(ExperimentalCompilerApi::class)

package com.ioc.compiler

import com.tschuchort.compiletesting.KotlinCompilation
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.lang.reflect.InvocationTargetException

class TestGraphTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `reports two implementations from test sources`() {
        val result = compile(
            """
            interface Repo

            class Second : Repo

            class First : Repo

            class Screen {
                @Inject
                lateinit var repo: Repo
            }
            """,
            folder.root,
            true
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.COMPILATION_ERROR, result.exitCode)
        assertTrue(
            result.messages,
            result.messages.contains("Several implementations of test.Repo: test.First, test.Second.")
        )
    }

    @Test
    fun `says that helpers of the test sources compete to be the fake`() {
        val result = compile(
            """
            interface Settings

            class MemorySettings : Settings

            class BrokenSettings : Settings

            private class HiddenSettings : Settings

            class Screen {
                @Inject
                lateinit var settings: Settings
            }
            """,
            folder.newFolder(),
            true
        )

        assertEquals(
            listOf(
                "e: Several implementations of test.Settings: test.BrokenSettings, test.MemorySettings. " +
                    "Requested by Screen.settings. These classes of the test sources compete to be the fake. " +
                    "Make the helpers private or anonymous, or give all but one a qualifier."
            ),
            result.messages.lines().filter { it.startsWith("e: ") }
        )
    }

    @Test
    fun `throws for a missing implementation only when it is requested`() {
        val result = compile(
            """
            interface Repo

            @Singleton
            class Service(val repo: Repo)

            class Screen {
                @Inject
                lateinit var service: Service
            }

            class Other
            """,
            folder.root,
            true
        )
        val message = "No implementation of test.Repo. Requested by Service.repo. " +
            "Add a class that implements it in a module with the com.ioc.di plugin."

        result.create("Other")

        repeat(2) {
            val failure = assertThrows(InvocationTargetException::class.java) {
                result.create("Screen")
            }
            assertEquals(message, failure.cause?.message)
        }
    }

    @Test
    fun `leaves the first requester out of the stored failure`() {
        val result = compile(
            """
            interface Repo

            class Service(val repo: Repo)

            class First {
                @Inject
                lateinit var service: Service
            }

            class Second {
                @Inject
                lateinit var service: Service
            }
            """,
            folder.root,
            true
        )

        val failure = assertThrows(InvocationTargetException::class.java) {
            result.create("Second")
        }

        assertEquals(
            "No implementation of test.Repo. Requested by Service.repo. Add a class that implements it in a module with the com.ioc.di plugin.",
            failure.cause?.message
        )
    }

    @Test
    fun `throws for a cycle and an unbuildable parameter instead of failing the compilation`() {
        val result = compile(
            """
            class First(val second: Second)

            class Second(val first: First)

            class Api(val hosts: List<String>)

            class Cycle {
                @Inject
                lateinit var first: First
            }

            class Screen {
                @Inject
                lateinit var api: Api
            }
            """,
            folder.root,
            true
        )

        val cycle = assertThrows(InvocationTargetException::class.java) {
            result.create("Cycle")
        }
        val unbuildable = assertThrows(InvocationTargetException::class.java) {
            result.create("Screen")
        }

        assertEquals(
            "Dependency cycle: test.First -> test.Second -> test.First. " +
                "Requested by First.second -> Second.first. " +
                "Use Lazy<...> on one of these dependencies to break the cycle.",
            cycle.cause?.message
        )
        assertEquals(
            "Cannot build kotlin.collections.List<kotlin.String>. Requested by Api.hosts.",
            unbuildable.cause?.message
        )
    }
}
