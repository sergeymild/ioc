package com.ioc.gradle

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ViewModelRebuildTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var project: Fixture

    @Test
    fun `follows a changed constructor of a hidden view model`() {
        project = Fixture(folder.newFolder("viewModel"))
        project.create()
        val repo = System.getProperty("repo")
        project.write(
            "settings.gradle.kts",
            """
            dependencyResolutionManagement {
                repositories {
                    maven(url = "$repo")
                    google()
                    mavenCentral()
                }
            }
            include(":api", ":data", ":wiring", ":feature", ":app")
            """
        )
        project.write(
            "data/build.gradle.kts",
            """
            plugins {
                `java-library`
                id("org.jetbrains.kotlin.jvm")
                id("com.ioc.di")
            }

            dependencies {
                implementation(project(":api"))
                implementation("androidx.lifecycle:lifecycle-viewmodel-savedstate:${System.getProperty("lifecycleVersion")}")
            }
            """
        )
        project.write(
            "data/src/main/kotlin/Profile.kt",
            """
            package fixture.data

            import androidx.lifecycle.ViewModelStore
            import androidx.lifecycle.ViewModelStoreOwner
            import com.ioc.Inject

            class Profile : ViewModelStoreOwner {
                override val viewModelStore = ViewModelStore()

                @Inject
                lateinit var model: ProfileModel

                fun source(): String {
                    return model.source()
                }
            }
            """
        )
        model("First")
        project.compile()
        assertEquals("First", source())

        model("Second")

        project.assertIncrementalBuild(
            listOf(
                "Profile.model -> ProfileModel (fixture.data), ViewModel",
                "ProfileModel.url -> Second (fixture.data)"
            ),
            folder.newFolder("clean")
        )
        assertEquals("Second", source())
    }

    private fun model(url: String) {
        project.write(
            "data/src/main/kotlin/ProfileModel.kt",
            """
            package fixture.data

            import androidx.lifecycle.ViewModel

            class First

            class Second

            class ProfileModel(private val url: $url) : ViewModel() {
                fun source(): String {
                    return url.javaClass.simpleName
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
