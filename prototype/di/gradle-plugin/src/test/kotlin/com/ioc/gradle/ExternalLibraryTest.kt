package com.ioc.gradle

import org.gradle.testkit.runner.GradleRunner
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ExternalLibraryTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `builds a class from a library hidden from app`() {
        val project = Fixture(folder.newFolder("external"))
        project.create()
        publishLibrary(folder.newFolder("lib"), folder.root.resolve("external/libs"), "1.0", "class Dispatcher")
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
                implementation("fixture:lib:1.0")
            }
            """
        )
        project.write(
            "data/src/main/kotlin/Database.kt",
            """
            package fixture.data

            import fixture.lib.Dispatcher

            class Database(val dispatcher: Dispatcher)
            """
        )
        project.write(
            "app/src/main/kotlin/DataScreen.kt",
            """
            package fixture.app

            import com.ioc.Inject
            import fixture.data.Database

            class DataScreen {
                @Inject
                lateinit var database: Database
            }
            """
        )

        project.compile()

        assertTrue(project.report().contains("Database.dispatcher -> Dispatcher (fixture.lib)"))
    }

    @Test
    fun `builds the graph from the library version that runs`() {
        val project = Fixture(folder.newFolder("versions"))
        project.create()
        val libs = folder.root.resolve("versions/libs")
        publishLibrary(folder.newFolder("lib1.0"), libs, "1.0", "class Thing")
        publishLibrary(folder.newFolder("lib2.0"), libs, "2.0", "class Extra\n\nclass Thing(val extra: Extra)")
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
                implementation("fixture:lib:2.0")
            }
            """
        )
        project.write(
            "app/build.gradle.kts",
            """
            plugins {
                `java-library`
                id("org.jetbrains.kotlin.jvm")
                id("com.ioc.di")
            }

            dependencies {
                implementation(project(":feature"))
                implementation(project(":wiring"))
                implementation("fixture:lib:1.0")
            }

            ioc { graph.set(true) }
            """
        )
        project.write(
            "app/src/main/kotlin/ThingScreen.kt",
            """
            package fixture.app

            import com.ioc.Inject
            import fixture.lib.Thing

            class ThingScreen {
                @Inject
                lateinit var thing: Thing
            }
            """
        )

        project.compile()

        assertTrue(project.report().contains("Thing.extra -> Extra (fixture.lib)"))
    }
}

internal fun publishLibrary(root: File, target: File, version: String, source: String) {
    val library = Fixture(root)
    library.write("settings.gradle.kts", "rootProject.name = \"lib\"")
    library.write("gradle.properties", "org.gradle.jvmargs=-Xmx1g -XX:MaxMetaspaceSize=1g\norg.gradle.vfs.watch=false")
    library.write(
        "build.gradle.kts",
        """
        buildscript {
            repositories {
                mavenCentral()
            }
            dependencies {
                classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:${System.getProperty("kotlinVersion")}")
            }
        }

        apply(plugin = "org.jetbrains.kotlin.jvm")
        apply(plugin = "maven-publish")

        repositories {
            mavenCentral()
        }

        group = "fixture"
        version = "$version"

        configure<PublishingExtension> {
            publications {
                create<MavenPublication>("maven") {
                    from(components["java"])
                }
            }
            repositories {
                maven(url = "${target.toURI()}")
            }
        }
        """
    )
    library.write("src/main/kotlin/Library.kt", "package fixture.lib\n\n$source")
    GradleRunner.create()
        .withProjectDir(root)
        .withTestKitDir(File(System.getProperty("testKit")))
        .withArguments("publish", "-Pkotlin.compiler.execution.strategy=in-process", "--quiet")
        .build()
}
