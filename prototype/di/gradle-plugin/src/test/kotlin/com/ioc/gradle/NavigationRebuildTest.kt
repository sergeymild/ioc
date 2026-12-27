package com.ioc.gradle

import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val HOME = "screen Home -> HomeScreen() (fixture.data)"

class NavigationRebuildTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var project: Fixture

    @Before
    fun create() {
        project = Fixture(folder.newFolder("navigation"))
        project.create()
        val repo = System.getProperty("repo")
        val kotlinVersion = System.getProperty("kotlinVersion")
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
            "build.gradle.kts",
            """
            buildscript {
                repositories {
                    maven(url = "$repo")
                    google()
                    mavenCentral()
                }
                dependencies {
                    classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:$kotlinVersion")
                    classpath("org.jetbrains.kotlin:compose-compiler-gradle-plugin:$kotlinVersion")
                    classpath("org.jetbrains.kotlin:kotlin-serialization:$kotlinVersion")
                    classpath("com.ioc:gradle-plugin:$VERSION")
                }
            }
            """
        )
        module("api", "org.jetbrains.kotlin.plugin.serialization", "api(\"com.ioc:runtime-navigation:$VERSION\")")
        module("data", "org.jetbrains.kotlin.plugin.compose", "implementation(project(\":api\"))")
        module(
            "app",
            "org.jetbrains.kotlin.plugin.compose",
            "implementation(project(\":feature\"))\n                implementation(project(\":wiring\"))",
            "ioc { graph.set(true) }"
        )
        route("Home")
        screen("HomeScreen", "Home")
        app("Home")
        project.compile()
    }

    @Test
    fun `adds, removes and changes a screen of a hidden module`() {
        step(HOME)

        route("Details")
        screen("DetailsScreen", "Details")
        step("screen Details -> DetailsScreen() (fixture.data)", HOME)

        screen("DetailsScreen", "Details", "Panel")
        step(HOME, "screen Details -> Panel() (fixture.data)")

        project.delete("data/src/main/kotlin/DetailsScreen.kt")
        project.delete("api/src/main/kotlin/Details.kt")
        step(HOME)

        route("Details")
        screen("HomeScreen", "Details")
        project.delete("api/src/main/kotlin/Home.kt")
        app("Details")
        step("screen Details -> HomeScreen() (fixture.data)")
    }

    @Test
    fun `fails after a screen is removed or doubled`() {
        step(HOME)

        project.delete("data/src/main/kotlin/HomeScreen.kt")
        assertEquals(
            listOf("e: No screen for the route fixture.api.Home. Add a @Screen function for it."),
            errors()
        )

        screen("HomeScreen", "Home")
        screen("Second", "Home")
        assertEquals(
            listOf("e: Several screens for the route fixture.api.Home: fixture.data.HomeScreen(), fixture.data.Second()."),
            errors()
        )
    }

    @Test
    fun `finds the screens of modules with the same name`() {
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
            include(":api", ":data", ":wiring", ":feature", ":app", ":login:ui", ":profile:ui")
            """
        )
        for (name in listOf("Login", "Profile")) {
            val module = "${name.lowercase()}/ui"
            route(name)
            module(
                module,
                "org.jetbrains.kotlin.plugin.compose",
                "implementation(project(\":api\"))",
                "kotlin { compilerOptions { moduleName.set(\"ui\") } }"
            )
            screen("Screen", name, "Screen", module, "ui", "@file:JvmName(\"${name}ScreenKt\")")
        }
        module(
            "app",
            "org.jetbrains.kotlin.plugin.compose",
            "implementation(project(\":feature\"))\n                implementation(project(\":wiring\"))\n" +
                "                implementation(project(\":login:ui\"))\n" +
                "                implementation(project(\":profile:ui\"))",
            "ioc { graph.set(true) }"
        )

        step(
            HOME,
            "screen Login -> Screen() (fixture.ui)",
            "screen Profile -> Screen() (fixture.ui)"
        )
    }

    private fun errors(): List<String> {
        return project.compileAndFail().output.lines().filter { it.startsWith("e: ") }
    }

    private fun step(vararg screens: String) {
        project.assertIncrementalBuild(screens.toList(), folder.newFolder())
    }

    private fun route(name: String) {
        project.write(
            "api/src/main/kotlin/$name.kt",
            """
            package fixture.api

            import com.ioc.Route
            import kotlinx.serialization.Serializable

            @Serializable
            data object $name : Route
            """
        )
    }

    private fun screen(
        file: String,
        route: String,
        name: String = file,
        module: String = "data",
        packageName: String = "data",
        header: String = ""
    ) {
        project.write(
            "$module/src/main/kotlin/$file.kt",
            """
            ${header.trim()}
            package fixture.$packageName

            import androidx.compose.runtime.Composable
            import com.ioc.Screen
            import fixture.api.$route

            @Screen
            @Composable
            fun $name(route: $route) {
            }
            """
        )
    }

    private fun app(start: String) {
        project.write(
            "app/src/main/kotlin/App.kt",
            """
            package fixture.app

            import androidx.compose.runtime.Composable
            import com.ioc.AppNavigation
            import fixture.api.$start

            @Composable
            fun App() {
                AppNavigation($start)
            }
            """
        )
    }

    private fun module(name: String, plugin: String, dependencies: String, extra: String = "") {
        val version = System.getProperty("composeVersion")
        project.write(
            "$name/build.gradle.kts",
            """
            plugins {
                `java-library`
                id("org.jetbrains.kotlin.jvm")
                id("$plugin")
                id("com.ioc.di")
            }

            dependencies {
                implementation("androidx.compose.runtime:runtime:$version")
                $dependencies
            }

            $extra
            """
        )
    }
}
