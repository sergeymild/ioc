package com.ioc.gradle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val LINK = ":app:linkDebugExecutableIosSimulatorArm64"
private const val COMPILE = ":app:compileKotlinIosSimulatorArm64"

class KmpTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var project: KmpFixture

    @Before
    fun setUp() {
        project = KmpFixture(folder.newFolder("kmp"))
        project.create()
    }

    @Test
    fun `builds a graph per platform from a hidden module`() {
        project.build(":app:jvmTest", LINK, ":app:compileCommonMainKotlinMetadata")

        assertEquals(
            listOf("Greeter.repo -> IosUserRepo (fixture.data)", "IosUserRepo.names -> Names (fixture.data)"),
            project.report()
        )
        assertTrue(!project.root.resolve("app/build/ioc/jvm/main").exists())
    }

    @Test
    fun `injects the platform implementation on the simulator`() {
        project.build(LINK)

        assertEquals("ios shared\n", project.runExecutable())
        project.testOnSimulator()
    }

    @Test
    fun `links a test binary with per-file caches`() {
        project.cacheNativeFiles()

        project.build(":app:linkDebugTestIosSimulatorArm64")

        project.testOnSimulator()
    }

    @Test
    fun `replaces an implementation with a fake from commonTest`() {
        project.write(
            "app/src/commonTest/kotlin/FakeTest.kt",
            """
            package fixture.app

            import fixture.api.UserRepo
            import fixture.feature.Greeter
            import kotlin.test.Test
            import kotlin.test.assertEquals

            class FakeUserRepo : UserRepo {
                override fun name(): String {
                    return "fake"
                }
            }

            class FakeTest {
                @Test
                fun greets() {
                    assertEquals("fake", Greeter().greet())
                }
            }
            """
        )
        project.delete("app/src/jvmTest/kotlin/PlatformTest.kt")
        project.delete("app/src/iosTest/kotlin/PlatformTest.kt")

        project.build(":app:jvmTest", ":app:linkDebugTestIosSimulatorArm64")

        project.testOnSimulator()
    }

    @Test
    fun `leaves a defaulted argument out on iOS`() {
        project.write(
            "data/src/commonMain/kotlin/Names.kt",
            """
            package fixture.data

            import com.ioc.Singleton

            @Singleton
            class Names(val shared: String = "shared")
            """
        )

        project.build(LINK)

        assertEquals(
            listOf(
                "Greeter.repo -> IosUserRepo (fixture.data)",
                "IosUserRepo.names -> Names (fixture.data)",
                "Names.shared -> default"
            ),
            project.report()
        )
        assertEquals("ios shared\n", project.runExecutable())
    }

    @Test
    fun `fails the build of the platform without an implementation`() {
        project.delete("data/src/iosMain/kotlin/IosUserRepo.kt")

        val output = project.buildAndFail(COMPILE).output

        assertEquals(
            listOf(
                "e: No implementation of fixture.api.UserRepo. Requested by Greeter.repo. " +
                    "Add a class that implements it in a module with the com.ioc.di plugin."
            ),
            output.lines().filter { it.startsWith("e: ") }
        )
        project.build(":app:jvmTest")
    }

    @Test
    fun `rebuilds the graph like a clean build after changes in a hidden module`() {
        val both = listOf("Greeter.repo -> IosUserRepo (fixture.data)", "IosUserRepo.names -> Names (fixture.data)")
        val other = listOf("Greeter.repo -> OtherUserRepo (fixture.data)", "OtherUserRepo.names -> Names (fixture.data)")
        project.cacheNativeFiles()
        project.build(LINK)

        project.repo("ios", "Other")
        assertEquals(
            listOf(
                "e: Several implementations of fixture.api.UserRepo: fixture.data.IosUserRepo, " +
                    "fixture.data.OtherUserRepo. Requested by Greeter.repo. Give all but one a qualifier."
            ),
            project.buildAndFail(LINK).output.lines().filter { it.startsWith("e: ") }
        )

        project.delete("data/src/iosMain/kotlin/IosUserRepo.kt")
        project.build(LINK)
        assertEquals(other, project.report())

        project.delete("data/src/iosMain/kotlin/OtherUserRepo.kt")
        project.repo("ios", "Ios")
        project.build(LINK)
        assertEquals(both, project.report())
    }

    @Test
    fun `links an external library with injected fields`() {
        val publish = """
            apply(plugin = "maven-publish")
            group = "fixture"
            version = "1.0"
            configure<PublishingExtension> {
                repositories {
                    maven(url = rootDir.resolve("libs"))
                }
            }
        """.trimIndent()
        project.cacheNativeFiles()
        project.module("api", "", publish)
        project.module("feature", "api(project(\":api\"))", publish)
        project.build(
            ":api:publishAllPublicationsToMavenRepository",
            ":feature:publishAllPublicationsToMavenRepository"
        )
        project.module(
            "app",
            """
            implementation("fixture:feature:1.0")
            implementation(project(":wiring"))
            """,
            "kotlin { compilerOptions { allWarningsAsErrors.set(true) } }"
        )
        project.module("data", "implementation(\"fixture:api:1.0\")")
        project.write(
            "settings.gradle.kts",
            project.root.resolve("settings.gradle.kts").readText()
                .replace("\":api\", ", "").replace("\":feature\", ", "")
        )

        project.build(LINK)

        assertEquals("ios shared\n", project.runExecutable())
    }

    @Test
    fun `says at run time that a program has no graph`() {
        project.module(
            "app",
            """
            implementation(project(":feature"))
            implementation(project(":wiring"))
            """,
            "ioc { graph.set(false) }"
        )

        project.build(LINK)

        assertTrue(
            project.runExecutable().contains(
                "Cannot build fixture.api.UserRepo, this program has no graph. Requested by Greeter.repo. " +
                    "Set ioc { graph.set(true) } in the module that builds the framework or executable."
            )
        )
    }

    @Test
    fun `makes another thread wait for the registration on iOS`() {
        project.write(
            "feature/src/iosMain/kotlin/Early.kt",
            """
            @file:OptIn(ExperimentalStdlibApi::class, ExperimentalForeignApi::class, ObsoleteWorkersApi::class)
            @file:Suppress("DEPRECATION")

            package fixture.feature

            import kotlin.native.EagerInitialization
            import kotlin.native.concurrent.ObsoleteWorkersApi
            import kotlin.native.concurrent.TransferMode
            import kotlin.native.concurrent.Worker
            import kotlin.time.TimeSource
            import kotlinx.cinterop.ExperimentalForeignApi
            import platform.posix.usleep

            @EagerInitialization
            val otherThread = Worker.start().execute(TransferMode.SAFE, {}) {
                runCatching { Greeter().greet() }.getOrElse { it.message.orEmpty() }
            }

            @EagerInitialization
            val pause = usleep(300_000u)

            @EagerInitialization
            val sameThread = TimeSource.Monotonic.markNow().let { start ->
                val result = runCatching { Greeter().greet() }.getOrElse { it.message.orEmpty() }
                "${'$'}{start.elapsedNow().inWholeSeconds} ${'$'}result"
            }
            """
        )
        project.write(
            "app/src/iosMain/kotlin/Main.kt",
            """
            @file:OptIn(kotlin.native.concurrent.ObsoleteWorkersApi::class)

            package fixture.app

            import fixture.feature.otherThread
            import fixture.feature.sameThread

            fun main() {
                println(otherThread.result)
                println(sameThread)
            }
            """
        )

        project.build(LINK)

        assertEquals(
            "ios shared\n0 Cannot build fixture.api.UserRepo, this program has no graph. Requested by Greeter.repo. " +
                "Set ioc { graph.set(true) } in the module that builds the framework or executable.\n",
            project.runExecutable()
        )
    }

    @Test
    fun `takes one entry from an annotated expect and actual`() {
        expectedPlatform("@Dependency ")
        project.write(
            "app/src/jvmTest/kotlin/ScreenTest.kt",
            """
            package fixture.app

            import fixture.feature.Screen
            import kotlin.test.Test
            import kotlin.test.assertEquals

            class ScreenTest {
                @Test
                fun injects() {
                    assertEquals("jvm jvm", Screen().text())
                }
            }
            """
        )
        project.write(
            "app/src/iosMain/kotlin/Main.kt",
            """
            package fixture.app

            import fixture.feature.Screen

            fun main() {
                println(Screen().text())
            }
            """
        )

        project.build(":app:jvmTest", LINK)

        assertEquals("ios ios\n", project.runExecutable())
    }

    @Test
    fun `asks for the annotation on the actual function when only the expect has it`() {
        expectedPlatform("")
        project.module(
            "app",
            """
            implementation(project(":feature"))
            implementation(project(":wiring"))
            """,
            "ioc { graph.set(true) }"
        )
        val errors = listOf(
            "e: No implementation of fixture.feature.Device. Requested by Screen.device. " +
                "Add a class that implements it in a module with the com.ioc.di plugin."
        )

        for (task in listOf(":app:compileKotlinJvm", COMPILE)) {
            val output = project.buildAndFail(task).output

            assertEquals(errors, output.lines().filter { it.startsWith("e: ") })
        }
    }

    private fun expectedPlatform(annotation: String) {
        project.write(
            "feature/src/commonMain/kotlin/Screen.kt",
            """
            package fixture.feature

            import com.ioc.Dependency
            import com.ioc.Inject

            interface Device {
                val model: String
            }

            interface Named {
                fun name(): String
            }

            @Dependency
            expect fun device(): Device

            expect class Platform() : Named {
                override fun name(): String
            }

            class Screen {
                @Inject
                lateinit var device: Device

                @Inject
                lateinit var platform: Named

                fun text(): String {
                    return device.model + " " + platform.name()
                }
            }
            """
        )
        for (source in listOf("jvm", "ios")) {
            project.write(
                "feature/src/${source}Main/kotlin/Actual.kt",
                """
                package fixture.feature

                import com.ioc.Dependency

                ${annotation}actual fun device(): Device {
                    return object : Device {
                        override val model = "$source"
                    }
                }

                actual class Platform : Named {
                    actual override fun name(): String {
                        return "$source"
                    }
                }
                """
            )
        }
    }

    @Test
    fun `gives singletons, lazies, qualifiers and providers to an iOS program`() {
        project.write(
            "api/src/commonMain/kotlin/Types.kt",
            """
            package fixture.api

            interface Counter
            interface Engine
            interface Heavy

            class Port(val number: Int)
            class Host(val name: String)
            class Secret(val value: String)

            object Created {
                var heavy = 0
            }
            """
        )
        project.write(
            "data/src/commonMain/kotlin/Parts.kt",
            """
            package fixture.data

            import com.ioc.Dependency
            import com.ioc.Qualifier
            import com.ioc.Singleton
            import fixture.api.Counter
            import fixture.api.Created
            import fixture.api.Engine
            import fixture.api.Heavy
            import fixture.api.Host
            import fixture.api.Port
            import fixture.api.Secret

            @Singleton
            class OneCounter : Counter

            @Qualifier("fast")
            class FastEngine : Engine

            @Qualifier("slow")
            class SlowEngine : Engine

            class BigHeavy : Heavy {
                init {
                    Created.heavy += 1
                }
            }

            @Dependency
            fun port(): Port {
                return Port(80)
            }

            @Dependency
            internal fun secret(): Secret {
                return Secret("hidden")
            }

            @Dependency
            val host: Host
                get() = Host("local")
            """
        )
        project.write(
            "feature/src/commonMain/kotlin/Screen.kt",
            """
            package fixture.feature

            import com.ioc.Inject
            import com.ioc.Qualifier
            import fixture.api.Counter
            import fixture.api.Created
            import fixture.api.Engine
            import fixture.api.Heavy
            import fixture.api.Host
            import fixture.api.Port
            import fixture.api.Secret

            class Box<T> {
                @Inject
                lateinit var port: Port
            }

            class Screen {
                @Inject
                lateinit var first: Counter

                @Inject
                lateinit var second: Counter

                @Inject
                lateinit var heavy: Lazy<Heavy>

                @Inject
                @Qualifier("fast")
                lateinit var fast: Engine

                @Inject
                @Qualifier("slow")
                lateinit var slow: Engine

                @Inject
                lateinit var host: Host

                @Inject
                lateinit var secret: Secret

                fun describe(): List<String> {
                    val before = Created.heavy
                    heavy.value
                    heavy.value
                    return listOf(
                        "singleton ${'$'}{first === second}",
                        "lazy ${'$'}before ${'$'}{Created.heavy}",
                        "qualifiers ${'$'}{fast::class.simpleName} ${'$'}{slow::class.simpleName}",
                        "providers ${'$'}{Box<Int>().port.number} ${'$'}{host.name} ${'$'}{secret.value}"
                    )
                }
            }
            """
        )
        project.write(
            "app/src/iosMain/kotlin/Main.kt",
            """
            package fixture.app

            import fixture.feature.Screen

            fun main() {
                Screen().describe().forEach { println(it) }
            }
            """
        )

        project.build(LINK)

        assertEquals(
            "singleton true\nlazy 0 1\nqualifiers FastEngine SlowEngine\nproviders 80 local hidden\n",
            project.runExecutable()
        )
    }

    @Test
    fun `reports a cycle on iOS`() {
        project.write(
            "feature/src/commonMain/kotlin/Cycle.kt",
            """
            package fixture.feature

            import com.ioc.Inject

            class Player(val playlist: Playlist)

            class Playlist(val player: Player)

            class Screen {
                @Inject
                lateinit var player: Player
            }
            """
        )

        val output = project.buildAndFail(COMPILE).output

        assertEquals(
            listOf(
                "e: Dependency cycle: fixture.feature.Player -> fixture.feature.Playlist -> fixture.feature.Player. " +
                    "Requested by Screen.player -> Player.playlist -> Playlist.player. " +
                    "Use Lazy<...> on one of these dependencies to break the cycle."
            ),
            output.lines().filter { it.startsWith("e: ") }
        )
    }

    @Test
    fun `keeps fakes and singletons in a test that sees the graph of a dependency`() {
        project.module("data", "implementation(project(\":api\"))", "kotlin { iosSimulatorArm64 { binaries.framework() } }")
        project.module(
            "app",
            """
            implementation(project(":feature"))
            implementation(project(":wiring"))
            implementation(project(":data"))
            """,
            "ioc { graph.set(false) }"
        )
        project.delete("app/src/jvmTest/kotlin/PlatformTest.kt")
        project.delete("app/src/iosTest/kotlin/PlatformTest.kt")
        project.write(
            "app/src/commonTest/kotlin/FakeTest.kt",
            """
            package fixture.app

            import com.ioc.Inject
            import fixture.api.UserRepo
            import fixture.data.Names
            import fixture.feature.Greeter
            import kotlin.test.Test
            import kotlin.test.assertEquals
            import kotlin.test.assertSame

            class FakeUserRepo : UserRepo {
                override fun name(): String {
                    return "fake"
                }
            }

            class Twice {
                @Inject
                lateinit var first: Names

                @Inject
                lateinit var second: Names
            }

            class FakeTest {
                @Test
                fun greets() {
                    assertEquals("fake", Greeter().greet())
                }

                @Test
                fun `shares the singleton`() {
                    assertSame(Twice().first, Twice().second)
                }
            }
            """
        )

        project.build(":app:linkDebugTestIosSimulatorArm64")

        project.testOnSimulator()
    }

    @Test
    fun `lets the graph of the program win over the graph of a framework it depends on`() {
        project.module("data", "implementation(project(\":api\"))", "kotlin { iosSimulatorArm64 { binaries.framework() } }")
        project.module(
            "app",
            """
            implementation(project(":feature"))
            implementation(project(":wiring"))
            implementation(project(":data"))
            """
        )
        project.write(
            "data/src/commonMain/kotlin/Shared.kt",
            """
            package fixture.data

            import com.ioc.Inject
            import com.ioc.Singleton

            object Created {
                var both = 0
                var only = 0
            }

            @Singleton
            class Both {
                init {
                    Created.both += 1
                }
            }

            @Singleton
            class SharedOnly {
                init {
                    Created.only += 1
                }
            }

            open class Theme {
                open val name = "plain"
            }

            class SharedScreen {
                @Inject
                lateinit var both: Both

                @Inject
                lateinit var only: SharedOnly

                @Inject
                lateinit var theme: Theme
            }
            """
        )
        project.write(
            "app/src/iosMain/kotlin/Main.kt",
            """
            package fixture.app

            import com.ioc.Dependency
            import com.ioc.Inject
            import fixture.data.Both
            import fixture.data.Created
            import fixture.data.SharedScreen
            import fixture.data.Theme

            class DarkTheme : Theme() {
                override val name = "dark"
            }

            @Dependency
            fun theme(): Theme {
                return DarkTheme()
            }

            class AppScreen {
                @Inject
                lateinit var both: Both
            }

            fun main() {
                val first = SharedScreen()
                val second = SharedScreen()
                val same = first.both === AppScreen().both && first.both === second.both && first.only === second.only
                println("${'$'}same ${'$'}{Created.both} ${'$'}{Created.only} ${'$'}{first.theme.name}")
            }
            """
        )

        project.build(LINK)

        assertTrue(project.root.resolve("data/build/ioc/iosSimulatorArm64/main/index.txt").exists())
        assertEquals("true 1 1 dark\n", project.runExecutable())
    }

    @Test
    fun `gives an iOS target without binaries no graph`() {
        project.module("data", "implementation(project(\":api\"))", "ioc { graph.set(true) }")

        project.build(":data:compileKotlinJvm", ":data:compileKotlinIosSimulatorArm64")

        val graphs = listOf("jvm/main", "iosSimulatorArm64/main")
            .filter { project.root.resolve("data/build/ioc/$it/index.txt").exists() }
        assertEquals(listOf("jvm/main"), graphs)
    }

    @Test
    fun `gives an iOS target without binaries no graph in a build from Xcode`() {
        project.runFromXcode()

        project.build(":data:compileKotlinIosSimulatorArm64")

        assertTrue(!project.root.resolve("data/build/ioc/iosSimulatorArm64/main").exists())
    }

    @Test
    fun `gives a module that names its Swift export module a graph`() {
        project.runFromXcode()
        project.module(
            "data",
            "implementation(project(\":api\"))",
            """
            kotlin {
                @OptIn(org.jetbrains.kotlin.gradle.swiftexport.ExperimentalSwiftExportDsl::class)
                swiftExport {
                    moduleName.set("Data")
                }
            }
            """
        )

        project.build(":data:compileKotlinIosSimulatorArm64")

        assertTrue(project.root.resolve("data/build/ioc/iosSimulatorArm64/main/index.txt").exists())
    }

    @Test
    fun `gives a library with a desktop graph none on iOS in a build from Xcode`() {
        project.runFromXcode()
        project.module("data", "implementation(project(\":api\"))", "ioc { graph.set(true) }")
        project.delete("data/src/iosMain/kotlin/IosUserRepo.kt")
        project.write(
            "data/src/commonMain/kotlin/Holder.kt",
            """
            package fixture.data

            import com.ioc.Inject
            import fixture.api.UserRepo

            class Holder {
                @Inject
                lateinit var repo: UserRepo
            }
            """
        )

        project.build(":data:compileKotlinIosSimulatorArm64")

        assertTrue(!project.root.resolve("data/build/ioc/iosSimulatorArm64/main").exists())
    }

    @Test
    fun `names the native graph file after the group and the build, not the folder`() {
        val first = graphFile(project)
        val elsewhere = KmpFixture(folder.newFolder("elsewhere"))
        elsewhere.create()
        val same = graphFile(elsewhere)
        elsewhere.module(
            "app",
            """
            implementation(project(":feature"))
            implementation(project(":wiring"))
            """,
            "group = \"org.example\""
        )
        val grouped = graphFile(elsewhere)
        project.rename("other")
        val renamed = graphFile(project)

        assertEquals(first, same)
        assertNotEquals(first, grouped)
        assertNotEquals(first, renamed)
    }

    private fun graphFile(fixture: KmpFixture): String {
        fixture.build(":app:linkDebugExecutableIosSimulatorArm64")
        val directory = fixture.root.resolve("app/build/generated/ioc/iosSimulatorArm64/main")
        return directory.list().orEmpty().single()
    }

    @Test
    fun `does not take a test executable for a program`() {
        project.module(
            "app",
            """
            implementation(project(":feature"))
            implementation(project(":wiring"))
            """,
            "kotlin { jvm { binaries { executable(\"test\") { mainClass.set(\"fixture.app.DesktopKt\") } } } }"
        )

        project.build(":app:compileKotlinJvm")

        assertTrue(!project.root.resolve("app/build/ioc/jvm/main").exists())
    }

    @Test
    fun `runs a JVM executable binary with a graph`() {
        project.module(
            "app",
            """
            implementation(project(":feature"))
            implementation(project(":wiring"))
            """,
            "kotlin { jvm { binaries { executable { mainClass.set(\"fixture.app.DesktopKt\") } } } }"
        )
        project.write(
            "app/src/jvmMain/kotlin/Desktop.kt",
            """
            package fixture.app

            import fixture.feature.Greeter

            fun main() {
                println(Greeter().greet())
            }
            """
        )

        assertEquals("jvm shared\n", project.build(":app:runJvm").output)
    }

    @Test
    fun `gives the Android target of a shared module no graph`() {
        project.write(
            "build.gradle.kts",
            project.root.resolve("build.gradle.kts").readText().replace(
                "dependencies {",
                "repositories { google() }\ndependencies {\nclasspath(\"com.android.tools.build:gradle:${System.getProperty("agpVersion")}\")"
            )
        )
        project.write(
            "settings.gradle.kts",
            project.root.resolve("settings.gradle.kts").readText() + "include(\":shared\")"
        )
        project.write(
            "shared/build.gradle.kts",
            """
            plugins {
                id("org.jetbrains.kotlin.multiplatform")
                id("com.android.kotlin.multiplatform.library")
                id("com.ioc.di")
            }

            kotlin {
                android {
                    namespace = "fixture.shared"
                    compileSdk = 37
                    minSdk = 24
                    withHostTest {}
                }
                jvm()
                sourceSets {
                    commonTest.dependencies {
                        implementation(kotlin("test"))
                    }
                }
            }

            ioc { graph.set(true) }
            """
        )
        project.write(
            "shared/src/commonMain/kotlin/Shared.kt",
            """
            package fixture.shared

            import com.ioc.Inject

            class Text

            class Screen {
                @Inject
                lateinit var text: Text
            }
            """
        )
        project.write("shared/src/commonTest/kotlin/Nothing.kt", "class Nothing0")

        project.build(":shared:compileKotlinJvm", ":shared:compileAndroidMain", ":shared:compileAndroidHostTest")

        val graphs = listOf("jvm/main", "android/main", "android/hostTest")
            .filter { project.root.resolve("shared/build/ioc/$it/index.txt").exists() }
        assertEquals(listOf("jvm/main", "android/hostTest"), graphs)
    }

    @Test
    fun `names the files of equal providers from a library on iOS`() {
        for ((file, parameter) in listOf("First" to "", "Second" to "names: Names")) {
            project.write(
                "data/src/iosMain/kotlin/$file.kt",
                """
                package fixture.data

                import com.ioc.Dependency
                import fixture.api.UserRepo

                @Dependency
                fun repo($parameter): UserRepo {
                    error("$file")
                }
                """
            )
        }
        project.delete("data/src/iosMain/kotlin/IosUserRepo.kt")

        val output = project.buildAndFail(COMPILE).output

        assertEquals(
            listOf(
                "e: Several implementations of fixture.api.UserRepo: fixture.data.repo() in FirstKt, " +
                    "fixture.data.repo() in SecondKt. Requested by Greeter.repo. Give all but one a qualifier."
            ),
            output.lines().filter { it.startsWith("e: ") }
        )
    }

    @Test
    fun `allows a test file named like the file of a provider`() {
        project.write(
            "app/src/commonMain/kotlin/Providers.kt",
            """
            package fixture.app

            import com.ioc.Dependency
            import com.ioc.Inject

            class Port(val number: Int)

            @Dependency
            fun port(): Port {
                return Port(80)
            }

            class Server {
                @Inject
                lateinit var port: Port
            }
            """
        )
        project.write(
            "app/src/commonTest/kotlin/Providers.kt",
            """
            package fixture.app

            fun expectedPort(): Int {
                return 80
            }
            """
        )

        project.build(":app:linkDebugTestIosSimulatorArm64")
    }

    @Test
    fun `rejects a ViewModel field on iOS`() {
        project.module(
            "feature",
            """
            api(project(":api"))
            api("org.jetbrains.androidx.lifecycle:lifecycle-viewmodel:2.11.0")
            """
        )
        project.write(
            "feature/src/commonMain/kotlin/Screen.kt",
            """
            package fixture.feature

            import androidx.lifecycle.ViewModel
            import com.ioc.Inject

            class Model : ViewModel()

            class Screen {
                @Inject
                lateinit var model: Model
            }
            """
        )

        val output = project.buildAndFail(":feature:compileKotlinIosSimulatorArm64").output

        assertEquals(
            listOf(
                "e: Cannot inject the ViewModel fixture.feature.Model into Screen.model. " +
                    "ViewModel fields work only on Android and the JVM so far."
            ),
            output.lines().filter { it.startsWith("e: ") }
        )
    }
}
