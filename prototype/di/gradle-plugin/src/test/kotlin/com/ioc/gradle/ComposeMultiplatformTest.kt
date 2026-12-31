package com.ioc.gradle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ComposeMultiplatformTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var project: KmpFixture

    private val compose = System.getProperty("composeMultiplatformVersion")

    @Before
    fun setUp() {
        project = KmpFixture(folder.newFolder("compose"))
        project.create()
        val repo = System.getProperty("repo")
        val kotlinVersion = System.getProperty("kotlinVersion")
        project.write(
            "build.gradle.kts",
            """
            buildscript {
                repositories {
                    maven(url = "$repo")
                    google()
                    mavenCentral()
                    gradlePluginPortal()
                }
                dependencies {
                    classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:$kotlinVersion")
                    classpath("org.jetbrains.kotlin:compose-compiler-gradle-plugin:$kotlinVersion")
                    classpath("org.jetbrains.kotlin:kotlin-serialization:$kotlinVersion")
                    classpath("org.jetbrains.compose:compose-gradle-plugin:$compose")
                    classpath("com.ioc:gradle-plugin:$VERSION")
                }
            }
            """
        )
        project.write("settings.gradle.kts", settings(":feature", ":app"))
        project.delete("feature/src/commonMain/kotlin/Greeter.kt")
        project.delete("app/src/jvmTest/kotlin/PlatformTest.kt")
        project.delete("app/src/iosTest/kotlin/PlatformTest.kt")
        project.delete("app/src/iosMain/kotlin/Main.kt")
        project.write("app/src/iosMain/kotlin/Main.kt", "package fixture.app\n\nfun main() {\n}")
        screens()
    }

    @Test
    fun `runs common screens with their ViewModels on desktop and iOS`() {
        module("feature", "", "")
        module("app", "implementation(project(\":feature\"))", "ioc { graph.set(true) }")

        project.build(":app:jvmTest", ":app:linkDebugTestIosSimulatorArm64")

        project.testOnSimulator()
    }

    @Test
    fun `links the screens of the graph of an iOS program`() {
        module("feature", "", "")
        module("app", "implementation(project(\":feature\"))", "")
        printScreens()

        project.build(":app:linkDebugExecutableIosSimulatorArm64")

        assertEquals("[Users, Details]\n", project.runExecutable())
    }

    @Test
    fun `links the screens of a program that uses a framework with screens of its own`() {
        module("feature", "", "kotlin { iosSimulatorArm64 { binaries.framework() } }")
        module("app", "implementation(project(\":feature\"))", "")
        printScreens()

        project.build(":app:linkDebugExecutableIosSimulatorArm64")

        assertEquals("[Users, Details]\n", project.runExecutable())
    }

    @Test
    fun `gives a Compose Desktop application a graph`() {
        module("feature", "", "")
        module(
            "app",
            "implementation(project(\":feature\"))",
            "compose.desktop { application { mainClass = \"fixture.app.MainKt\" } }"
        )

        project.build(":app:compileKotlinJvm")

        assertEquals(
            listOf("DetailsScreen.injectDetailsViewModel -> DetailsViewModel (fixture.feature), ViewModel"),
            project.report("app/build/ioc/jvm/main").filter { it.startsWith("DetailsScreen.") }
        )
    }

    @Test
    fun `keeps the graph of a Compose Desktop module whose compile tasks a script configures`() {
        module("feature", "", "")
        module(
            "app",
            "implementation(project(\":feature\"))",
            """
            compose.desktop { application { mainClass = "fixture.app.MainKt" } }

            tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile> {
                compilerOptions.allWarningsAsErrors.set(false)
            }
            """
        )

        project.build(":app:compileKotlinJvm")

        assertEquals(
            listOf("DetailsScreen.injectDetailsViewModel -> DetailsViewModel (fixture.feature), ViewModel"),
            project.report("app/build/ioc/jvm/main").filter { it.startsWith("DetailsScreen.") }
        )
    }

    @Test
    fun `keeps the graph of a JVM Compose Desktop module whose compile tasks a script configures`() {
        module("feature", "", "")
        project.write(
            "app/build.gradle.kts",
            """
            plugins {
                id("org.jetbrains.kotlin.jvm")
                id("com.ioc.di")
                id("org.jetbrains.compose")
                id("org.jetbrains.kotlin.plugin.compose")
            }

            dependencies {
                implementation(compose.desktop.currentOs)
            }

            compose.desktop { application { mainClass = "fixture.app.MainKt" } }

            tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile> {
                compilerOptions.allWarningsAsErrors.set(false)
            }
            """
        )
        project.write(
            "app/src/main/kotlin/Main.kt",
            """
            package fixture.app

            import com.ioc.Inject

            class Clock

            class Screen {
                @Inject
                lateinit var clock: Clock
            }

            fun main() {
                Screen()
            }
            """
        )

        project.build(":app:compileKotlin")

        assertEquals(
            listOf("Screen.clock -> Clock (fixture.app)"),
            project.report("app/build/ioc/main").filter { it.startsWith("Screen.") }
        )
    }

    @Test
    fun `builds the graph of a Compose Desktop application from the library version that runs`() {
        module("feature", "", "")
        publishThing()
        module(
            "app",
            "implementation(project(\":feature\"))",
            """
            kotlin {
                sourceSets {
                    jvmMain.dependencies {
                        implementation("fixture:lib:1.0")
                        runtimeOnly("fixture:lib:2.0")
                    }
                }
            }

            compose.desktop { application { mainClass = "fixture.app.MainKt" } }
            """
        )
        project.write("app/src/jvmMain/kotlin/ThingScreen.kt", thingScreen)

        project.build(":app:compileKotlinJvm")

        assertEquals(
            listOf("Thing.extra -> Extra (fixture.lib)"),
            project.report("app/build/ioc/jvm/main").filter { it.startsWith("Thing.") }
        )
    }

    @Test
    fun `builds the graph of a JVM Compose Desktop application from the library version that runs`() {
        publishThing()
        project.write(
            "app/build.gradle.kts",
            """
            plugins {
                id("org.jetbrains.kotlin.jvm")
                id("com.ioc.di")
                id("org.jetbrains.compose")
                id("org.jetbrains.kotlin.plugin.compose")
            }

            dependencies {
                implementation(compose.desktop.currentOs)
                implementation("fixture:lib:1.0")
                runtimeOnly("fixture:lib:2.0")
            }

            compose.desktop { application { mainClass = "fixture.app.MainKt" } }
            """
        )
        project.write("settings.gradle.kts", settings(":app"))
        project.write("app/src/main/kotlin/ThingScreen.kt", thingScreen)

        project.build(":app:compileKotlin")

        assertEquals(
            listOf("Thing.extra -> Extra (fixture.lib)"),
            project.report("app/build/ioc/main").filter { it.startsWith("Thing.") }
        )
    }

    private val thingScreen = """
        package fixture.app

        import com.ioc.Inject
        import fixture.lib.Thing

        class ThingScreen {
            @Inject
            lateinit var thing: Thing
        }
    """

    private fun publishThing() {
        val libs = project.root.resolve("libs")
        publishLibrary(folder.newFolder("lib1.0"), libs, "1.0", "class Thing")
        publishLibrary(folder.newFolder("lib2.0"), libs, "2.0", "class Extra\n\nclass Thing(val extra: Extra)")
    }

    @Test
    fun `gives no graph and no work to a module that only applies the Compose plugin`() {
        module("feature", "", "")
        module("app", "implementation(project(\":feature\"))", "")

        val result = project.build(":app:compileKotlinJvm")

        assertNull(result.task(":app:hashJvmMainIocClasses"))
        assertFalse(project.root.resolve("app/build/ioc/jvm/main").exists())
        val generated = project.root.resolve("app/build/generated/ioc/jvm/main").list().orEmpty()
        assertEquals(emptyList<String>(), generated.toList())
    }

    @Test
    fun `names the caller when an iOS program without a graph opens the navigation`() {
        module("feature", "", "")
        module("app", "implementation(project(\":feature\"))", "ioc { graph.set(false) }")
        project.write(
            "app/src/iosMain/kotlin/Main.kt",
            """
            @file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)

            package fixture.app

            import androidx.compose.runtime.AbstractApplier
            import androidx.compose.runtime.Composition
            import androidx.compose.runtime.CompositionLocalProvider
            import androidx.compose.runtime.Recomposer
            import androidx.compose.ui.platform.DefaultArchitectureComponentsOwner
            import androidx.lifecycle.enableSavedStateHandles
            import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
            import kotlin.coroutines.EmptyCoroutineContext

            class NoNodes : AbstractApplier<Unit>(Unit) {
                override fun insertTopDown(index: Int, instance: Unit) {}

                override fun insertBottomUp(index: Int, instance: Unit) {}

                override fun remove(index: Int, count: Int) {}

                override fun move(from: Int, to: Int, count: Int) {}

                override fun onClear() {}
            }

            fun main() {
                val owner = DefaultArchitectureComponentsOwner(enforceMainThread = false)
                owner.enableSavedStateHandles()
                try {
                    Composition(NoNodes(), Recomposer(EmptyCoroutineContext)).setContent {
                        CompositionLocalProvider(LocalViewModelStoreOwner provides owner) { App() }
                    }
                } catch (e: IllegalStateException) {
                    println(e.message)
                }
            }
            """
        )

        project.build(":app:linkDebugExecutableIosSimulatorArm64")

        assertEquals(
            "Cannot build the screens of AppNavigation, this program has no graph. Requested by App. " +
                "Set ioc { graph.set(true) } in the module that builds the framework or executable.",
            project.runExecutable().trimEnd().lines().last()
        )
    }

    private fun printScreens() {
        project.write(
            "app/src/iosMain/kotlin/Main.kt",
            """
            package fixture.app

            import com.ioc.AppScreen
            import com.ioc.Registry

            fun main() {
                val screens = Registry.get("navigation-screens", "screens", "main", null, null) as List<*>
                println(screens.map { (it as AppScreen).route.simpleName })
            }
            """
        )
    }

    private fun settings(vararg modules: String): String {
        val repo = System.getProperty("repo")
        return """
            dependencyResolutionManagement {
                repositories {
                    maven(url = "$repo")
                    maven(url = uri("libs"))
                    google()
                    mavenCentral()
                }
            }
            rootProject.name = "fixture"
            include(${modules.joinToString { "\"$it\"" }})
        """
    }

    private fun module(name: String, dependencies: String, extra: String) {
        val binaries = if (name != "app") "" else "binaries.executable { entryPoint = \"fixture.app.main\" }"
        val lifecycle = System.getProperty("jetbrainsLifecycleVersion")
        project.write(
            "$name/build.gradle.kts",
            """
            import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest

            plugins {
                id("org.jetbrains.kotlin.multiplatform")
                id("org.jetbrains.compose")
                id("org.jetbrains.kotlin.plugin.compose")
                id("org.jetbrains.kotlin.plugin.serialization")
                id("com.ioc.di")
            }

            kotlin {
                jvm()
                iosSimulatorArm64 {
                    $binaries
                }
                sourceSets {
                    commonMain.dependencies {
                        api("com.ioc:runtime-navigation:$VERSION")
                        api("org.jetbrains.compose.foundation:foundation:$compose")
                        api("org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-savedstate:$lifecycle")
                        ${dependencies.trim()}
                    }
                    commonTest.dependencies {
                        implementation(kotlin("test"))
                        implementation("org.jetbrains.compose.ui:ui-test:$compose")
                    }
                    jvmTest.dependencies {
                        implementation(compose.desktop.currentOs)
                    }
                }
            }

            tasks.withType<KotlinNativeSimulatorTest>().configureEach {
                standalone.set(false)
                device.set("${System.getProperty("iosDevice")}")
            }

            tasks.withType<Test>().configureEach {
                systemProperty("java.awt.headless", "true")
            }

            $extra
            """
        )
    }

    private fun screens() {
        project.write(
            "feature/src/commonMain/kotlin/Screens.kt",
            """
            package fixture.feature

            import androidx.compose.foundation.clickable
            import androidx.compose.foundation.layout.Column
            import androidx.compose.foundation.text.BasicText
            import androidx.compose.runtime.Composable
            import androidx.compose.ui.Modifier
            import androidx.lifecycle.SavedStateHandle
            import androidx.lifecycle.ViewModel
            import com.ioc.Navigator
            import com.ioc.Route
            import com.ioc.Screen
            import com.ioc.Singleton
            import com.ioc.inject
            import kotlinx.serialization.Serializable

            @Singleton
            class Log {
                val lines = mutableListOf<String>()
            }

            @Serializable
            data class Details(val userId: String) : Route

            class DetailsViewModel(
                val userId: String,
                val visits: Int,
                val format: (Int) -> String,
                val route: Details,
                private val log: Log,
                state: SavedStateHandle
            ) : ViewModel() {
                val opened: Int = (state.get<Int>("opened") ?: 0) + 1

                init {
                    state["opened"] = opened
                }

                override fun onCleared() {
                    log.lines.add("cleared " + userId)
                }
            }

            @Screen
            @Composable
            fun DetailsScreen(
                route: Details,
                model: DetailsViewModel = injectDetailsViewModel(
                    route.userId,
                    1,
                    { opened: Int -> "opened " + opened },
                    key = route.userId
                ),
                navigator: Navigator = inject()
            ) {
                Column {
                    BasicText("user " + model.userId + " " + model.format(model.opened))
                    BasicText("back", Modifier.clickable { navigator.back() })
                }
            }
            """
        )
        project.write(
            "app/src/commonMain/kotlin/App.kt",
            """
            package fixture.app

            import androidx.compose.foundation.clickable
            import androidx.compose.foundation.layout.Column
            import androidx.compose.foundation.text.BasicText
            import androidx.compose.runtime.Composable
            import androidx.compose.ui.Modifier
            import androidx.lifecycle.ViewModel
            import com.ioc.AppNavigation
            import com.ioc.Inject
            import com.ioc.Navigator
            import com.ioc.Route
            import com.ioc.Screen
            import com.ioc.inject
            import fixture.feature.Details
            import fixture.feature.Log
            import kotlinx.serialization.Serializable

            @Serializable
            data object Users : Route

            class UsersViewModel : ViewModel()

            class Logs {
                @Inject
                lateinit var log: Log
            }

            @Screen
            @Composable
            fun UsersScreen(
                route: Users,
                model: UsersViewModel = inject(),
                navigator: Navigator = inject()
            ) {
                Column {
                    BasicText("open 1", Modifier.clickable { navigator.open(Details("1")) })
                    BasicText("open 2", Modifier.clickable { navigator.open(Details("2")) })
                }
            }

            @Composable
            fun App() {
                AppNavigation(start = Users)
            }
            """
        )
        project.write(
            "app/src/commonTest/kotlin/AppTest.kt",
            """
            package fixture.app

            import androidx.compose.ui.test.ExperimentalTestApi
            import androidx.compose.ui.test.onNodeWithText
            import androidx.compose.ui.test.performClick
            import androidx.compose.ui.test.runComposeUiTest
            import kotlin.test.Test
            import kotlin.test.assertEquals

            class AppTest {
                @OptIn(ExperimentalTestApi::class)
                @Test
                fun opensTwoUsersAndGoesBack() = runComposeUiTest {
                    setContent { App() }

                    onNodeWithText("open 1").performClick()
                    onNodeWithText("user 1 opened 1").assertExists()
                    onNodeWithText("back").performClick()
                    onNodeWithText("open 2").performClick()
                    onNodeWithText("user 2 opened 1").assertExists()
                    onNodeWithText("back").performClick()
                    onNodeWithText("open 1").assertExists()
                    waitForIdle()

                    assertEquals(listOf("cleared 1", "cleared 2"), Logs().log.lines)
                }
            }
            """
        )
    }
}
