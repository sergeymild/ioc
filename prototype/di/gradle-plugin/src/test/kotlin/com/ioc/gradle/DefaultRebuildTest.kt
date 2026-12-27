package com.ioc.gradle

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val MISSING = "e: Cannot build kotlin.String. Requested by Screen.formatter -> Formatter.prefix."

class DefaultRebuildTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var project: Fixture

    @Test
    fun `follows a default added to and removed from a library`() {
        project = Fixture(folder.newFolder("defaults"))
        project.create()
        project.write(
            "app/src/main/kotlin/Screen.kt",
            """
            package fixture.app

            import com.ioc.Inject
            import fixture.feature.Formatter

            class Screen {
                @Inject
                lateinit var formatter: Formatter

                fun text(): String {
                    return formatter.prefix
                }
            }
            """
        )
        formatter("val prefix: String = \"first\"")
        project.compile()
        assertEquals("first", text())

        formatter("val prefix: String")
        project.assertIncrementalFailure(listOf(MISSING), folder.newFolder("removed"))

        formatter("val prefix: String = \"second\"")
        project.assertIncrementalBuild(
            listOf("Formatter.prefix -> default", "Screen.formatter -> Formatter (fixture.feature)"),
            folder.newFolder("added")
        )
        assertEquals("second", text())
    }

    private fun formatter(parameter: String) {
        project.write(
            "feature/src/main/kotlin/Formatter.kt",
            """
            package fixture.feature

            class Formatter($parameter)
            """
        )
    }

    private fun text(): Any {
        val screen = project.load("fixture.app.Screen")
        return screen.javaClass.getMethod("text").invoke(screen)
    }
}
