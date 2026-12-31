package com.ioc.gradle

import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ProviderRebuildTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var project: Fixture

    @Before
    fun setUp() {
        project = Fixture(folder.newFolder("provider"))
        project.create()
        project.write(
            "data/src/main/kotlin/Profile.kt",
            """
            package fixture.data

            import com.ioc.Inject
            import com.ioc.Qualifier

            @Qualifier
            annotation class Url

            @Qualifier
            annotation class Other

            class Profile {
                @Inject
                @Url
                lateinit var url: String

                fun source(): String {
                    return url
                }
            }
            """
        )
        addresses("@Url", "\"first\"", "@Other", "\"second\"")
        project.compile()
    }

    @Test
    fun `follows a new address without recompiling the app`() {
        assertEquals("first", source())

        addresses("@Url", "\"changed\"", "@Other", "\"second\"")
        val result = project.compile()

        assertEquals(TaskOutcome.SUCCESS, result.task(":data:compileKotlin")?.outcome)
        assertEquals(TaskOutcome.UP_TO_DATE, result.task(":app:compileKotlin")?.outcome)
        assertEquals("changed", source())
    }

    @Test
    fun `follows qualifiers that move between properties`() {
        addresses("@Other", "\"first\"", "@Url", "\"second\"")

        project.assertIncrementalBuild(
            listOf("Profile.url -> @Url second (fixture.data)", "unused: @Other first (fixture.data)"),
            folder.newFolder("clean")
        )
        assertEquals("second", source())
    }

    @Test
    fun `adds, removes and changes a provider function`() {
        val source = "data/src/main/kotlin/Extra.kt"
        val unchanged = arrayOf("Profile.url -> @Url first (fixture.data)", "unused: @Other second (fixture.data)")

        extra("")
        project.assertIncrementalBuild(
            listOf(*unchanged, "unused: extra() (fixture.data)"),
            folder.newFolder("added")
        )

        extra("database: Database")
        project.assertIncrementalBuild(
            listOf(*unchanged, "unused: extra(fixture.data.Database) (fixture.data)"),
            folder.newFolder("changed")
        )

        project.delete(source)
        project.assertIncrementalBuild(unchanged.toList(), folder.newFolder("removed"))

        extra("")
        project.assertIncrementalBuild(
            listOf(*unchanged, "unused: extra() (fixture.data)"),
            folder.newFolder("back")
        )
    }

    @Test
    fun `follows a new value of a const`() {
        constant("first")
        project.compile()
        assertEquals("first", source())

        constant("changed")

        project.assertIncrementalBuild(
            listOf("Profile.url -> @Url first (fixture.data)"),
            folder.newFolder("clean")
        )
        assertEquals("changed", source())
    }

    @Test
    fun `follows a new signature of a used provider`() {
        function("", "\"first\"")
        project.compile()
        assertEquals("first", source())

        function("database: Database", "database.javaClass.simpleName")

        project.assertIncrementalBuild(
            listOf(
                "Profile.url -> @Url first() (fixture.data)",
                "first.database -> Database (fixture.data)"
            ),
            folder.newFolder("clean")
        )
        assertEquals("Database", source())
    }

    @Test
    fun `takes providers of an external library and follows its version`() {
        publish("1.0", "fun address() = \"one\"")
        library("1.0")
        val unchanged = arrayOf("Profile.url -> @Url first (fixture.data)", "unused: @Other second (fixture.data)")

        project.assertIncrementalBuild(
            listOf(*unchanged, "Remote.address -> @Qualifier(\"lib\") address() (fixture.lib)"),
            folder.newFolder("first")
        )

        publish("2.0", "val address = \"two\"")
        library("2.0")

        project.assertIncrementalBuild(
            listOf(*unchanged, "Remote.address -> @Qualifier(\"lib\") address (fixture.lib)"),
            folder.newFolder("second")
        )
    }

    private fun constant(value: String) {
        project.write(
            "data/src/main/kotlin/Addresses.kt",
            """
            package fixture.data

            import com.ioc.Dependency

            @Dependency
            @Url
            const val first = "$value"
            """
        )
    }

    private fun function(parameters: String, value: String) {
        project.write(
            "data/src/main/kotlin/Addresses.kt",
            """
            package fixture.data

            import com.ioc.Dependency

            @Dependency
            @Url
            fun first($parameters) = $value
            """
        )
    }

    private fun library(version: String) {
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
        project.write(
            "data/src/main/kotlin/Remote.kt",
            """
            package fixture.data

            import com.ioc.Inject
            import com.ioc.Qualifier

            class Remote {
                @Inject
                @Qualifier("lib")
                lateinit var address: String
            }
            """
        )
    }

    private fun publish(version: String, provider: String) {
        val root = folder.newFolder("lib$version")
        val library = Fixture(root)
        val repo = System.getProperty("repo")
        library.write("settings.gradle.kts", "rootProject.name = \"lib\"")
        library.write("gradle.properties", "org.gradle.jvmargs=-Xmx1g -XX:MaxMetaspaceSize=1g\norg.gradle.vfs.watch=false")
        library.write(
            "build.gradle.kts",
            """
            buildscript {
                repositories {
                    maven(url = "$repo")
                    mavenCentral()
                }
                dependencies {
                    classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:${System.getProperty("kotlinVersion")}")
                    classpath("com.ioc:gradle-plugin:$VERSION")
                }
            }

            apply(plugin = "org.jetbrains.kotlin.jvm")
            apply(plugin = "com.ioc.di")
            apply(plugin = "maven-publish")

            repositories {
                maven(url = "$repo")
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
                    maven(url = "${folder.root.resolve("provider/libs").toURI()}")
                }
            }
            """
        )
        library.write(
            "src/main/kotlin/Library.kt",
            """
            package fixture.lib

            import com.ioc.Dependency
            import com.ioc.Qualifier

            @Dependency
            @Qualifier("lib")
            $provider
            """
        )
        GradleRunner.create()
            .withProjectDir(root)
            .withTestKitDir(File(System.getProperty("testKit")))
            .withArguments("publish", "-Pkotlin.compiler.execution.strategy=in-process", "--quiet")
            .build()
    }

    private fun addresses(first: String, firstValue: String, second: String, secondValue: String) {
        project.write(
            "data/src/main/kotlin/Addresses.kt",
            """
            package fixture.data

            import com.ioc.Dependency

            @Dependency
            $first
            val first = $firstValue

            @Dependency
            $second
            val second = $secondValue
            """
        )
    }

    private fun extra(parameters: String) {
        project.write(
            "data/src/main/kotlin/Extra.kt",
            """
            package fixture.data

            import com.ioc.Dependency

            class Extra

            @Dependency
            fun extra($parameters) = Extra()
            """
        )
    }

    private fun source(): Any {
        val profile = project.load("fixture.data.Profile")
        return profile.javaClass.getMethod("source").invoke(profile)
    }
}
