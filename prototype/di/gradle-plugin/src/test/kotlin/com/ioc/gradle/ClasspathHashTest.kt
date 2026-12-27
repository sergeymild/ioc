package com.ioc.gradle

import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ClasspathHashTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var root: File
    private lateinit var project: Fixture

    @Before
    fun setUp() {
        root = folder.newFolder("classpath")
        project = Fixture(root)
        project.create()
    }

    @Test
    fun `hashes again only the module that changed`() {
        project.compile()

        project.write("data/src/main/kotlin/Added.kt", "package fixture.data\n\nclass Added${System.nanoTime()}")
        val output = project.compile("--info").output

        assertEquals(
            listOf("> Transform data.jar (project ':data') with HashAbi"),
            output.lines().filter { it.startsWith("> Transform ") && it.endsWith(" with HashAbi") }
        )
    }

    @Test
    fun `follows a new version of a library hidden from app`() {
        val libs = File(root, "libs")
        publishLibrary(folder.newFolder("lib1"), libs, "1.0", "class Dispatcher")
        publishLibrary(folder.newFolder("lib2"), libs, "2.0", "class Extra\n\nclass Dispatcher(val extra: Extra)")
        dataLibrary("1.0")
        project.write(
            "data/src/main/kotlin/Database.kt",
            "package fixture.data\n\nclass Database(val dispatcher: fixture.lib.Dispatcher)"
        )
        screen("database: fixture.data.Database")
        project.compile()

        dataLibrary("2.0")

        project.assertIncrementalBuild(
            listOf(
                "Database.dispatcher -> Dispatcher (fixture.lib)",
                "Dispatcher.extra -> Extra (fixture.lib)",
                "Screen.database -> Database (fixture.data)"
            ),
            folder.newFolder("clean")
        )
    }

    @Test
    fun `follows a removed module`() {
        project.write("api/src/main/kotlin/Logger.kt", "package fixture.api\n\ninterface Logger")
        project.write(
            "data/src/main/kotlin/DataLogger.kt",
            "package fixture.data\n\nclass DataLogger : fixture.api.Logger"
        )
        project.write(
            "app/src/main/kotlin/Service.kt",
            "package fixture.app\n\nclass Service(val logger: fixture.api.Logger? = null)"
        )
        screen("service: Service")
        project.compile()
        assertEquals(
            listOf("Screen.service -> Service (fixture.app)", "Service.logger -> DataLogger (fixture.data)"),
            project.report().sorted()
        )

        project.write(
            "wiring/build.gradle.kts",
            """
            plugins {
                `java-library`
                id("org.jetbrains.kotlin.jvm")
                id("com.ioc.di")
            }
            """
        )

        project.assertIncrementalBuild(
            listOf("Screen.service -> Service (fixture.app)", "Service.logger -> default"),
            folder.newFolder("clean")
        )
    }

    @Test
    fun `accepts a file dependency that does not exist`() {
        File(root, "app/build.gradle.kts").appendText("\ndependencies { implementation(files(\"missing.jar\")) }\n")

        project.compile()
    }

    @Test
    fun `follows a changed class in a zip file dependency`() {
        val first = library("1.0", "class Dispatcher")
        val second = library("2.0", "class Extra\n\nclass Dispatcher(val extra: Extra)")
        val zip = File(root, "libs/library.zip")
        first.copyTo(zip)
        File(root, "app/build.gradle.kts")
            .appendText("\ndependencies { implementation(files(rootProject.file(\"libs/library.zip\"))) }\n")
        screen("dispatcher: fixture.lib.Dispatcher")
        project.compile()

        second.copyTo(zip, true)

        project.assertIncrementalBuild(
            listOf("Dispatcher.extra -> Extra (fixture.lib)", "Screen.dispatcher -> Dispatcher (fixture.lib)"),
            folder.newFolder("clean")
        )
    }

    @Test
    fun `follows a hidden artifact of a custom type`() {
        project.write("api/src/main/kotlin/Logger.kt", "package fixture.api\n\ninterface Logger")
        project.write(
            "app/src/main/kotlin/Service.kt",
            "package fixture.app\n\nclass Service(val logger: fixture.api.Logger? = null)"
        )
        File(root, "settings.gradle.kts").appendText("include(\":bundle\")\n")
        project.write(
            "bundle/build.gradle.kts",
            """
            configurations.consumable("bundle") {
                attributes {
                    attribute(Usage.USAGE_ATTRIBUTE, objects.named("java-runtime"))
                }
            }

            val bundled = tasks.register<Jar>("bundled") {
                dependsOn(":data:compileKotlin")
                from(rootProject.file("data/build/classes/kotlin/main"))
                destinationDirectory.set(layout.buildDirectory)
                archiveFileName.set("bundle.jar")
            }

            artifacts {
                add("bundle", layout.buildDirectory.file("bundle.jar").get().asFile) {
                    type = "shadow"
                    builtBy(bundled)
                }
            }
            """
        )
        File(root, "wiring/build.gradle.kts").writeText(
            File(root, "wiring/build.gradle.kts").readText().replace("\":data\"", "\":bundle\"")
        )
        screen("service: Service")
        project.compile()

        project.write(
            "data/src/main/kotlin/DataLogger.kt",
            "package fixture.data\n\nclass DataLogger : fixture.api.Logger"
        )

        project.assertIncrementalBuild(
            listOf("Screen.service -> Service (fixture.app)", "Service.logger -> DataLogger (fixture.data)"),
            folder.newFolder("clean")
        )
    }

    private fun library(version: String, source: String): File {
        val library = folder.newFolder("library$version")
        publishLibrary(library, File(library, "repo"), version, source)
        return File(library, "repo/fixture/lib/$version/lib-$version.jar")
    }

    private fun dataLibrary(version: String) {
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
                implementation("fixture:lib:$version")
            }
            """
        )
    }

    private fun screen(field: String) {
        project.write(
            "app/src/main/kotlin/Screen.kt",
            """
            package fixture.app

            import com.ioc.Inject

            class Screen {
                @Inject
                lateinit var $field
            }
            """
        )
    }
}
