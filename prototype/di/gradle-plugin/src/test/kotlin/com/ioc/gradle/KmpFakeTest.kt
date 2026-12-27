package com.ioc.gradle

import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val LINK_TEST = ":app:linkDebugTestIosSimulatorArm64"

class KmpFakeTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var project: KmpFixture

    @Before
    fun setUp() {
        project = KmpFixture(folder.newFolder("kmp"))
        project.createPlain()
        project.delete("app/src/jvmTest/kotlin/PlatformTest.kt")
        project.delete("app/src/iosTest/kotlin/PlatformTest.kt")
        project.plainClass("app/src/commonTest/kotlin/Fake.kt", "FakeRepo", "fake", "fixture.app")
        project.write(
            "app/src/commonTest/kotlin/FakeTest.kt",
            """
            package fixture.app

            import fixture.feature.Greeter
            import kotlin.test.Test
            import kotlin.test.assertEquals

            class FakeTest {
                @Test
                fun greets() {
                    assertEquals("fake", Greeter().greet())
                }
            }
            """
        )
    }

    @Test
    fun `replaces a plain class of a hidden module with a plain fake`() {
        project.build(":app:jvmTest", LINK_TEST)
        project.testOnSimulator()

        assertEquals(listOf("iosSimulatorArm64Test.fixture.app.FakeTest.greets"), project.passedOnSimulator())
    }

    @Test
    fun `replaces it in a test binary with per-file caches`() {
        project.cacheNativeFiles()

        project.build(LINK_TEST)
        project.testOnSimulator()

        assertEquals(listOf("iosSimulatorArm64Test.fixture.app.FakeTest.greets"), project.passedOnSimulator())
    }

    @Test
    fun `rejects an object fake`() {
        project.write(
            "app/src/commonTest/kotlin/Fake.kt",
            """
            package fixture.app

            import fixture.api.UserRepo

            object FakeRepo : UserRepo {
                override fun name(): String {
                    return "fake"
                }
            }
            """
        )
        val error = "e: fixture.app.FakeRepo is an object, it is not taken as an implementation of " +
            "fixture.api.UserRepo. Requested by Greeter.repo. " +
            "Make it a class or return it from a @Dependency property or function of type fixture.api.UserRepo."

        for (task in listOf(":app:compileTestKotlinJvm", ":app:compileTestKotlinIosSimulatorArm64")) {
            assertEquals(listOf(error), project.errors(task))
        }
    }

    @Test
    fun `lists two plain fakes`() {
        project.plainClass("app/src/commonTest/kotlin/Second.kt", "SecondRepo", "second", "fixture.app")
        val error = "e: Several implementations of fixture.api.UserRepo: fixture.app.FakeRepo, " +
            "fixture.app.SecondRepo. Requested by Greeter.repo. " +
            "These classes of the test sources compete to be the fake. " +
            "Make the helpers private or anonymous, or give all but one a qualifier."

        for (task in listOf(":app:compileTestKotlinJvm", ":app:compileTestKotlinIosSimulatorArm64")) {
            assertEquals(listOf(error), project.errors(task))
        }
    }
}
