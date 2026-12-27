@file:OptIn(ExperimentalCompilerApi::class)

package com.ioc.compiler

import com.tschuchort.compiletesting.JvmCompilationResult
import com.tschuchort.compiletesting.KotlinCompilation
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ViewViewModelTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun build(code: String, test: Boolean = false): JvmCompilationResult {
        return compile(
            code,
            folder.newFolder(),
            test,
            packages = mapOf("android.view" to "open class View"),
            header = "package test\n\nimport androidx.lifecycle.SavedStateHandle\n" +
                "import androidx.lifecycle.ViewModel\nimport android.view.View"
        )
    }

    private fun errors(result: JvmCompilationResult): List<String> {
        return result.messages.lines().filter { it.startsWith("e:") }.map { it.removePrefix("e: ") }
    }

    @Test
    fun `accepts a view model field in a view and in its abstract base`() {
        val result = build(
            """
            class Model : ViewModel()

            abstract class BasePlayer : View() {
                @Inject
                lateinit var model: Model
            }

            class Player : BasePlayer()
            """
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
    }

    @Test
    fun `rejects SavedStateHandle in the view model of a view`() {
        for (test in listOf(false, true)) {
            val result = build(
                """
                class Model(state: SavedStateHandle) : ViewModel()

                class Player : View() {
                    @Inject
                    lateinit var model: Model
                }
                """,
                test
            )

            assertEquals(
                listOf(
                    "SavedStateHandle is not available in the ViewModel of a View: test.Model. " +
                        "Requested by Player.model -> Model.state. " +
                        "Pass the data from the View or move the ViewModel to an activity or a fragment."
                ),
                errors(result)
            )
        }
    }
}
