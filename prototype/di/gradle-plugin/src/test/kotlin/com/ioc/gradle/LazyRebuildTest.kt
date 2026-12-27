package com.ioc.gradle

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LazyRebuildTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var project: Fixture

    @Test
    fun `follows a change to Lazy in a hidden module`() {
        project = Fixture(folder.newFolder("lazy"))
        project.create()
        profile("Model", "model.source()")
        model("First", "url.javaClass.simpleName")
        project.compile()
        assertEquals("First", source())

        profile("Lazy<Model>", "model.value.source()")
        model("Lazy<First>", "url.value.javaClass.simpleName")

        project.assertIncrementalBuild(
            listOf(
                "Profile.model -> lazy Model (fixture.data)",
                "Model.url -> lazy First (fixture.data)"
            ),
            folder.newFolder("clean")
        )
        assertEquals("First", source())

        profile("Model", "model.source()")
        model("First", "url.javaClass.simpleName")

        project.assertIncrementalBuild(
            listOf(
                "Profile.model -> Model (fixture.data)",
                "Model.url -> First (fixture.data)"
            ),
            folder.newFolder("back")
        )
        assertEquals("First", source())
    }

    private fun profile(type: String, source: String) {
        project.write(
            "data/src/main/kotlin/Profile.kt",
            """
            package fixture.data

            import com.ioc.Inject

            class Profile {
                @Inject
                lateinit var model: $type

                fun source(): String {
                    return $source
                }
            }
            """
        )
    }

    private fun model(type: String, source: String) {
        project.write(
            "data/src/main/kotlin/Model.kt",
            """
            package fixture.data

            class First

            class Model(private val url: $type) {
                fun source(): String {
                    return $source
                }
            }
            """
        )
    }

    private fun source(): Any {
        val profile = project.load("fixture.data.Profile")
        return profile.javaClass.getMethod("source").invoke(profile)
    }
}
