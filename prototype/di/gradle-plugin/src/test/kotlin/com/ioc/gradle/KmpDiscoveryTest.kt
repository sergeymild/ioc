package com.ioc.gradle

import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

private const val LINK = ":app:linkDebugExecutableIosSimulatorArm64"
private const val COMPILE = ":app:compileKotlinIosSimulatorArm64"

class KmpDiscoveryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var project: KmpFixture

    @Before
    fun setUp() {
        project = KmpFixture(folder.newFolder("kmp"))
        project.createPlain()
    }

    private val found = listOf("Greeter.repo -> PlainRepo (fixture.data)")

    @Test
    fun `finds a plain class of a hidden module on every platform`() {
        project.build(":app:jvmTest", LINK)

        assertEquals(found, project.report())
        assertEquals("ios shared\n", project.runExecutable())
        project.testOnSimulator()
        assertEquals(listOf("iosSimulatorArm64Test.fixture.app.PlatformTest.greets"), project.passedOnSimulator())
    }

    @Test
    fun `follows a hierarchy through a module without the plugin`() {
        val settings = File(project.root, "settings.gradle.kts")
        settings.writeText(settings.readText().replace("\":api\",", "\":api\", \":base\","))
        project.write(
            "base/build.gradle.kts",
            """
            plugins {
                id("org.jetbrains.kotlin.multiplatform")
            }

            kotlin {
                jvm()
                iosSimulatorArm64()
                sourceSets.commonMain.dependencies {
                    api(project(":api"))
                }
            }
            """
        )
        project.write(
            "base/src/commonMain/kotlin/BaseRepo.kt",
            """
            package fixture.base

            import fixture.api.UserRepo

            abstract class BaseRepo : UserRepo
            """
        )
        project.module("data", "implementation(project(\":api\"))\nimplementation(project(\":base\"))")
        for (platform in listOf("jvm", "ios")) {
            project.write(
                "data/src/${platform}Main/kotlin/${platform}Repo.kt",
                """
                package fixture.data

                import fixture.base.BaseRepo

                class PlainRepo : BaseRepo() {
                    override fun name(): String {
                        return "$platform shared"
                    }
                }
                """
            )
        }

        project.build(LINK)

        assertEquals(found, project.report())
        assertEquals("ios shared\n", project.runExecutable())
    }

    @Test
    fun `lists a test class next to its open superclass`() {
        project.write(
            "app/src/iosTest/kotlin/Players.kt",
            """
            package fixture.app

            import com.ioc.Inject

            open class Player

            class SlowPlayer : Player()

            class Screen {
                @Inject
                lateinit var player: Player
            }
            """
        )

        assertEquals(
            listOf(
                "e: Several implementations of fixture.app.Player: fixture.app.Player, fixture.app.SlowPlayer. " +
                    "Requested by Screen.player. These classes of the test sources compete to be the fake. " +
                    "Make the helpers private or anonymous, or give all but one a qualifier."
            ),
            project.errors(":app:compileTestKotlinIosSimulatorArm64")
        )
    }

    @Test
    fun `rejects a class requested inside a private class of the graph module`() {
        project.write(
            "app/src/iosMain/kotlin/Main.kt",
            """
            package fixture.app

            import com.ioc.Inject

            private class Outer {
                class Player

                class Screen {
                    @Inject
                    lateinit var player: Player
                }
            }

            fun main() {
                println(Outer.Screen())
            }
            """
        )
        project.delete("app/src/iosTest/kotlin/PlatformTest.kt")

        assertEquals(
            listOf(
                "e: Cannot build fixture.app.Outer.Player, it is not public or internal. " +
                    "Requested by Outer.Screen.player."
            ),
            project.errors(COMPILE)
        )
    }

    @Test
    fun `rejects a class requested inside a private class of another module`() {
        project.write(
            "data/src/commonMain/kotlin/Hidden.kt",
            """
            package fixture.data

            import com.ioc.Inject

            private class Outer {
                class Player

                class Screen {
                    @Inject
                    lateinit var player: Player
                }
            }
            """
        )

        assertEquals(
            listOf(
                "e: Cannot build fixture.data.Outer.Player, it is not public or internal. " +
                    "Requested by Outer.Screen.player."
            ),
            project.errors(COMPILE)
        )
    }

    @Test
    fun `names the class that cannot be built`() {
        for (platform in listOf("jvm", "ios")) {
            project.write(
                "data/src/${platform}Main/kotlin/${platform}Repo.kt",
                """
                package fixture.data

                import fixture.api.UserRepo

                class PlainRepo private constructor() : UserRepo {
                    override fun name(): String {
                        return "$platform"
                    }
                }
                """
            )
        }

        assertEquals(
            listOf(
                "e: No implementation of fixture.api.UserRepo. Requested by Greeter.repo. " +
                    "fixture.data.PlainRepo has no public or internal primary constructor. " +
                    "Change it or return an implementation from a @Dependency property or function " +
                    "of type fixture.api.UserRepo."
            ),
            project.errors(COMPILE)
        )
    }

    @Test
    fun `finds a subclass with the requested qualifier of an open class`() {
        project.write(
            "data/src/commonMain/kotlin/Clock.kt",
            """
            package fixture.data

            import com.ioc.Qualifier

            @Qualifier
            annotation class Fast

            open class Clock {
                open fun name(): String {
                    return "slow"
                }
            }

            @Fast
            class FastClock : Clock() {
                override fun name(): String {
                    return "fast"
                }
            }
            """
        )
        project.write(
            "app/src/iosMain/kotlin/Main.kt",
            """
            package fixture.app

            import com.ioc.Inject
            import fixture.data.Clock
            import fixture.data.Fast

            class Holder {
                @Inject
                lateinit var clock: Clock

                @Inject
                @Fast
                lateinit var fast: Clock
            }

            fun main() {
                val holder = Holder()
                println(listOf(holder.clock.name(), holder.fast.name()))
            }
            """
        )
        project.module("app", "implementation(project(\":feature\"))\nimplementation(project(\":data\"))")
        project.delete("app/src/iosTest/kotlin/PlatformTest.kt")

        project.build(LINK)

        assertEquals("[slow, fast]\n", project.runExecutable())
    }

    @Test
    fun `lists two plain classes`() {
        project.plainClass("data/src/iosMain/kotlin/Other.kt", "OtherRepo", "other")

        assertEquals(
            listOf(
                "e: Several implementations of fixture.api.UserRepo: fixture.data.OtherRepo, " +
                    "fixture.data.PlainRepo. Requested by Greeter.repo. Give all but one a qualifier."
            ),
            project.errors(COMPILE)
        )
    }

    @Test
    fun `resolves qualifiers, classes of the graph module, internal classes and singletons`() {
        project.write(
            "api/src/commonMain/kotlin/Types.kt",
            """
            package fixture.api

            interface Clock {
                fun name(): String
            }

            interface Screen {
                fun name(): String
            }

            abstract class Log {
                abstract fun name(): String
            }
            """
        )
        project.write(
            "data/src/commonMain/kotlin/Parts.kt",
            """
            package fixture.data

            import com.ioc.Qualifier
            import com.ioc.Singleton
            import fixture.api.Clock
            import fixture.api.Log

            @Qualifier
            annotation class Fast

            class SlowClock : Clock {
                override fun name(): String {
                    return "slow"
                }
            }

            @Fast
            class FastClock : Clock {
                override fun name(): String {
                    return "fast"
                }
            }

            abstract class FileLog : Log()

            @Singleton
            internal class DiskLog : FileLog() {
                override fun name(): String {
                    return "disk"
                }
            }

            private class Hidden : Log() {
                override fun name(): String {
                    return "hidden"
                }
            }

            private class Outer {
                class Nested : Log() {
                    override fun name(): String {
                        return "nested"
                    }
                }
            }
            """
        )
        project.write(
            "app/src/iosMain/kotlin/Main.kt",
            """
            package fixture.app

            import com.ioc.Inject
            import fixture.api.Clock
            import fixture.api.Log
            import fixture.api.Screen
            import fixture.data.Fast

            class HomeScreen : Screen {
                override fun name(): String {
                    return "home"
                }
            }

            class Holder {
                @Inject
                lateinit var clock: Clock

                @Inject
                @Fast
                lateinit var fast: Clock

                @Inject
                lateinit var screen: Screen

                @Inject
                lateinit var log: Log
            }

            fun main() {
                val holder = Holder()
                println(listOf(holder.clock.name(), holder.fast.name(), holder.screen.name(), holder.log.name()))
                println(holder.log === Holder().log)
            }
            """
        )
        project.module(
            "app",
            """
            implementation(project(":feature"))
            implementation(project(":wiring"))
            implementation(project(":data"))
            """
        )
        project.delete("app/src/iosTest/kotlin/PlatformTest.kt")

        project.build(LINK)

        assertEquals("[slow, fast, home, disk]\ntrue\n", project.runExecutable())
    }

    @Test
    fun `takes the actual class and never the expect`() {
        project.write(
            "feature/src/commonMain/kotlin/Screen.kt",
            """
            package fixture.feature

            import com.ioc.Inject

            interface Named {
                fun name(): String
            }

            expect class Platform() : Named {
                override fun name(): String
            }

            class Screen {
                @Inject
                lateinit var platform: Named
            }
            """
        )
        for (source in listOf("jvm", "ios")) {
            project.write(
                "feature/src/${source}Main/kotlin/Actual.kt",
                """
                package fixture.feature

                actual class Platform : Named {
                    actual override fun name(): String {
                        return "$source"
                    }
                }
                """
            )
        }
        project.write(
            "app/src/iosMain/kotlin/Main.kt",
            """
            package fixture.app

            import fixture.feature.Screen

            fun main() {
                println(Screen().platform.name())
            }
            """
        )

        project.build(":app:compileKotlinJvm", LINK)

        assertEquals("ios\n", project.runExecutable())
    }

    @Test
    fun `takes a provider over a class`() {
        project.write(
            "data/src/iosMain/kotlin/Provided.kt",
            """
            package fixture.data

            import com.ioc.Dependency
            import fixture.api.UserRepo

            @Dependency
            fun repo(): UserRepo {
                return object : UserRepo {
                    override fun name(): String {
                        return "provided"
                    }
                }
            }
            """
        )

        project.build(LINK)

        assertEquals("provided\n", project.runExecutable())
    }

    @Test
    fun `names the object that is the only implementation`() {
        project.write(
            "data/src/iosMain/kotlin/iosRepo.kt",
            """
            package fixture.data

            import fixture.api.UserRepo

            object ObjectRepo : UserRepo {
                override fun name(): String {
                    return "object"
                }
            }
            """
        )

        assertEquals(
            listOf(
                "e: No implementation of fixture.api.UserRepo. Requested by Greeter.repo. " +
                    "fixture.data.ObjectRepo is an object. Make it a class or return it from a @Dependency " +
                    "property or function of type fixture.api.UserRepo."
            ),
            project.errors(COMPILE)
        )
    }

    @Test
    fun `takes a provider of the final module over a class that a framework found`() {
        project.module(
            "feature",
            """
            api(project(":api"))
            implementation(project(":data"))
            """,
            "kotlin { iosSimulatorArm64 { binaries.framework() } }\nioc { graph.set(true) }"
        )
        project.write(
            "app/src/iosMain/kotlin/Provided.kt",
            """
            package fixture.app

            import com.ioc.Dependency
            import fixture.api.UserRepo

            @Dependency
            fun repo(): UserRepo {
                return object : UserRepo {
                    override fun name(): String {
                        return "provided"
                    }
                }
            }
            """
        )

        project.build(":feature:linkDebugFrameworkIosSimulatorArm64", LINK)

        assertEquals(found, project.report("feature/build/ioc/iosSimulatorArm64/main"))
        assertEquals("provided\n", project.runExecutable())
    }
}
