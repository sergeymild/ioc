package com.ioc.gradle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.lang.reflect.InvocationTargetException

class UnitTestGraphTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var project: Fixture

    @Before
    fun setUp() {
        project = Fixture(folder.newFolder("tests"))
        project.create()
        project.write(
            "api/src/main/kotlin/UserRepo.kt",
            """
            package fixture.api

            interface UserRepo {
                fun userName(): String
            }
            """
        )
        repo("data/src/main/kotlin", "data", "UserRepoImpl", "user")
        project.write(
            "feature/src/main/kotlin/ProfileScreen.kt",
            """
            package fixture.feature

            import com.ioc.Inject
            import fixture.api.UserRepo

            class ProfileScreen {
                @Inject
                lateinit var repo: UserRepo

                fun userName(): String {
                    return repo.userName()
                }
            }
            """
        )
        for (module in listOf("feature", "app")) {
            project.write("$module/src/test/kotlin/Sample.kt", "package fixture.$module\n\nclass Sample")
        }
    }

    @Test
    fun `gives a feature test its fake without the implementation module`() {
        fake("feature")

        project.compileTests()

        assertEquals("fake", userName("feature"))
        assertEquals(
            listOf("ProfileScreen.repo -> FakeUserRepo (fixture.feature)"),
            project.report("feature/build/ioc/test").filterNot { it.startsWith("unused:") }
        )
    }

    @Test
    fun `gives app tests the hidden implementation`() {
        project.compileTests()

        assertEquals("user", userName("app"))
    }

    @Test
    fun `prefers a fake over main code and reports the replacement`() {
        fake("app")

        project.compileTests()

        assertEquals("fake", userName("app"))
        assertTrue(
            project.report("app/build/ioc/test")
                .contains("ProfileScreen.repo -> FakeUserRepo (fixture.app), replaces UserRepoImpl")
        )
    }

    @Test
    fun `prefers a fake subclass over an exact provider`() {
        project.write(
            "app/src/main/kotlin/Store.kt",
            """
            package fixture.app

            import com.ioc.Inject

            open class Store

            class Shelf {
                @Inject
                lateinit var store: Store
            }
            """
        )
        project.write(
            "app/src/test/kotlin/FakeStore.kt",
            """
            package fixture.app

            class FakeStore : Store()
            """
        )

        project.compileTests()

        assertTrue(
            project.report("app/build/ioc/test")
                .contains("Shelf.store -> FakeStore (fixture.app), replaces Store")
        )
    }

    @Test
    fun `keeps fakes out of the main graph`() {
        fake("app")
        fake("feature")

        project.compileTests()

        assertEquals("user", userName(null))
        assertTrue(project.report().none { it.contains("FakeUserRepo") })
    }

    @Test
    fun `follows an added and a removed fake`() {
        project.compileTests()
        val failure = assertThrows(InvocationTargetException::class.java) {
            userName("feature")
        }
        assertTrue(failure.cause?.message.orEmpty().startsWith("No implementation of fixture.api.UserRepo."))

        fake("feature")
        project.compileTests()
        assertEquals("fake", userName("feature"))

        project.delete("feature/src/test/kotlin/FakeUserRepo.kt")
        project.compileTests()
        val removed = assertThrows(InvocationTargetException::class.java) {
            userName("feature")
        }
        assertEquals(failure.cause?.message, removed.cause?.message)
    }

    @Test
    fun `runs the test task of a module without tests`() {
        project.run(":data:test")
    }

    @Test
    fun `gives a custom test source set a test graph`() {
        integrationTest()
        project.write(
            "app/src/integrationTest/kotlin/Check.kt",
            """
            package fixture.app

            import com.ioc.Inject
            import fixture.feature.ProfileScreen

            class Check {
                @Inject
                lateinit var screen: ProfileScreen
            }
            """
        )

        project.run(":app:compileIntegrationTestKotlin")

        assertTrue(
            project.report("app/build/ioc/integrationTest")
                .contains("Check.screen -> ProfileScreen (fixture.feature)")
        )
    }

    @Test
    fun `compiles a custom test source set without sources`() {
        integrationTest()

        project.run(":app:compileIntegrationTestKotlin")
    }

    private fun integrationTest() {
        project.write(
            "app/build.gradle.kts",
            """
            plugins {
                `java-library`
                id("org.jetbrains.kotlin.jvm")
                id("com.ioc.di")
            }

            sourceSets {
                create("integrationTest") {
                    compileClasspath += sourceSets.main.get().output
                }
            }

            configurations["integrationTestImplementation"].extendsFrom(configurations.implementation.get())

            dependencies {
                implementation(project(":feature"))
                implementation(project(":wiring"))
            }

            ioc { graph.set(true) }
            """
        )
    }

    private fun fake(module: String) {
        repo("$module/src/test/kotlin", module, "FakeUserRepo", "fake")
    }

    private fun repo(directory: String, module: String, name: String, userName: String) {
        project.write(
            "$directory/$name.kt",
            """
            package fixture.$module

            import fixture.api.UserRepo

            class $name : UserRepo {
                override fun userName(): String {
                    return "$userName"
                }
            }
            """
        )
    }

    private fun userName(tests: String?): Any {
        val screen = project.load("fixture.feature.ProfileScreen", tests)
        return screen.javaClass.getMethod("userName").invoke(screen)
    }
}
