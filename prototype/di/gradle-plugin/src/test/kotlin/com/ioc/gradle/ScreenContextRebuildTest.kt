package com.ioc.gradle

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val MISSING = "e: fixture.data.DarkTheme needs the context of a screen, " +
    "but fixture.app.Screen is not an activity, a fragment or a View. Requested by Screen.theme -> " +
    "DarkTheme.context. Request it in an activity, a fragment, a View or with inject()."

class ScreenContextRebuildTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var project: Fixture

    @Test
    fun `follows @ScreenContext added to and removed from a hidden module`() {
        project = Fixture(folder.newFolder("screen"))
        project.create()
        project.write("api/src/main/kotlin/Context.kt", "package android.content\n\nabstract class Context")
        project.write("api/src/main/kotlin/Theme.kt", "package fixture.api\n\ninterface Theme")
        project.write(
            "app/src/main/kotlin/Screen.kt",
            """
            package fixture.app

            import com.ioc.Inject
            import fixture.api.Theme

            class Screen {
                @Inject
                lateinit var theme: Theme
            }
            """
        )
        theme("")
        project.compile()
        val application = listOf(
            "DarkTheme.context -> androidContext() (com.ioc)",
            "Screen.theme -> DarkTheme (fixture.data)"
        )
        project.assertIncrementalBuild(application, folder.newFolder("first"))

        theme("@ScreenContext ")
        project.assertIncrementalFailure(listOf(MISSING), folder.newFolder("screen context"))

        theme("")
        project.assertIncrementalBuild(application, folder.newFolder("removed"))
    }

    private fun theme(annotation: String) {
        project.write(
            "data/src/main/kotlin/DarkTheme.kt",
            """
            package fixture.data

            import android.content.Context
            import com.ioc.ScreenContext
            import fixture.api.Theme

            class DarkTheme(${annotation}val context: Context) : Theme
            """
        )
    }
}
