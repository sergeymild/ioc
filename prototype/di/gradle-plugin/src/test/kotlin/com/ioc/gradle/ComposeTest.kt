package com.ioc.gradle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ComposeTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var project: Fixture

    @Before
    fun create() {
        project = Fixture(folder.newFolder("compose"))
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
                    classpath("com.ioc:gradle-plugin:$VERSION")
                }
            }
            """
        )
        composeModule("data", "implementation(project(\":api\"))")
        composeModule("feature", "api(project(\":api\"))")
        composeModule(
            "app",
            """
            implementation(project(":feature"))
            implementation(project(":wiring"))
            """,
            "ioc { graph.set(true) }"
        )
    }

    @Test
    fun `adds the compose runtime only to modules with compose`() {
        val app = compileClasspath("app")
        val wiring = compileClasspath("wiring")

        assertTrue(app, app.contains("com.ioc:runtime-compose:$VERSION"))
        assertTrue(wiring, wiring.contains("com.ioc:runtime:$VERSION"))
        assertFalse(wiring, wiring.contains("compose"))
    }

    @Test
    fun `follows requests of app files`() {
        project.write("app/src/main/kotlin/Other.kt", "package fixture.app\n\nclass Other")
        screen("app", "Body", "val screen: Screen = inject()")
        project.compile()
        assertEquals(listOf("Body.screen -> Screen (fixture.app)"), project.report())

        project.write("app/src/main/kotlin/Other.kt", "package fixture.app\n\nclass Changed")
        step("Body.screen -> Screen (fixture.app)")

        screen("app", "Lambda", "val content: @Composable () -> Unit = { val feature = inject<fixture.feature.Feature>() }")
        step("Body.screen -> Screen (fixture.app)", "Lambda.feature -> Feature (fixture.feature)")

        screen("app", "Body", "")
        step("Lambda.feature -> Feature (fixture.feature)")

        project.delete("app/src/main/kotlin/Lambda.kt")
        step()
    }

    @Test
    fun `follows requests of a library and of a hidden module`() {
        parameter("feature", "Panel", "feature: Feature = inject()")
        parameter("data", "Hidden", "database: Database = inject()")
        project.compile()
        assertEquals(
            listOf(
                "Hidden.database -> Database (fixture.data)",
                "Panel.feature -> Feature (fixture.feature)"
            ),
            project.report()
        )

        parameter("feature", "Panel", "lazy: Lazy<Feature> = inject()")
        step("Hidden.database -> Database (fixture.data)", "Panel.lazy -> lazy Feature (fixture.feature)")

        parameter("feature", "Panel", "")
        step("Hidden.database -> Database (fixture.data)")

        project.delete("data/src/main/kotlin/Hidden.kt")
        step()
    }

    @Test
    fun `keeps the requests of modules with the same name`() {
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
        composeModule(
            "app",
            """
            implementation(project(":login:ui"))
            implementation(project(":profile:ui"))
            implementation(project(":wiring"))
            implementation(project(":feature"))
            """,
            "ioc { graph.set(true) }"
        )
        for ((module, name) in listOf("login" to "Login", "profile" to "Profile")) {
            composeModule("$module/ui", "", "kotlin { compilerOptions { moduleName.set(\"ui\") } }")
            file(
                "$module/ui/src/main/kotlin/Screen.kt",
                "fixture.$module",
                "class $name\n\n@Composable\nfun ${name}Screen(value: $name = inject()) {\n}"
            )
        }
        project.compile()

        assertEquals(
            listOf(
                "LoginScreen.value -> Login (fixture.login)",
                "ProfileScreen.value -> Profile (fixture.profile)"
            ),
            project.report()
        )
    }

    @Test
    fun `keeps the requests of files with the same name in one module`() {
        file("app/src/main/kotlin/one/src/Screen.kt", "fixture.app", "@Composable\nfun First(screen: Screen = inject()) {\n}")
        project.compile()
        file(
            "app/src/main/kotlin/two/src/Screen.kt",
            "fixture.app",
            "@Composable\nfun Second(screen: Screen = inject()) {\n}",
            "@file:JvmName(\"Other\")\n\n"
        )
        step("First.screen -> Screen (fixture.app)", "Second.screen -> Screen (fixture.app)")

        project.delete("app/src/main/kotlin/one/src/Screen.kt")
        step("Second.screen -> Screen (fixture.app)")
    }

    @Test
    fun `says that the compiler plugin order is lost`() {
        composeModule(
            "app",
            """
            implementation(project(":feature"))
            implementation(project(":wiring"))
            """,
            "ioc { graph.set(true) }\n\n" +
                "afterEvaluate {\n" +
                "    tasks.named<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>(\"compileKotlin\") {\n" +
                "        compilerOptions.freeCompilerArgs.set(emptyList<String>())\n" +
                "    }\n" +
                "}"
        )
        parameter("app", "Body", "screen: Screen = inject()")

        val errors = project.compileAndFail().output.lines().filter { it.startsWith("e: ") }

        assertEquals(
            listOf(
                "e: inject() in Body was already changed by the Compose compiler plugin, " +
                    "com.ioc.di has to run first. Keep " +
                    "-Xcompiler-plugin-order=com.ioc.di>androidx.compose.compiler.plugins.kotlin " +
                    "in the compiler arguments."
            ),
            errors
        )
    }

    private fun compileClasspath(module: String): String {
        val output = project.run(":$module:dependencies").output
        return output.substringAfter("\ncompileClasspath - ").substringBefore("\n\n")
    }

    private fun step(vararg report: String) {
        project.assertIncrementalBuild(report.toList(), folder.newFolder())
    }

    private fun screen(module: String, name: String, body: String) {
        file("$module/src/main/kotlin/$name.kt", "fixture.$module", "@Composable\nfun $name() {\n    $body\n}")
    }

    private fun parameter(module: String, name: String, parameter: String) {
        file("$module/src/main/kotlin/$name.kt", "fixture.$module", "@Composable\nfun $name($parameter) {\n}")
    }

    private fun file(path: String, packageName: String, code: String, header: String = "") {
        project.write(
            path,
            "${header}package $packageName\n\n" +
                "import androidx.compose.runtime.Composable\nimport com.ioc.inject\n\n$code"
        )
    }

    private fun composeModule(name: String, dependencies: String, extra: String = "") {
        val version = System.getProperty("composeVersion")
        project.write(
            "$name/build.gradle.kts",
            """
            plugins {
                `java-library`
                id("org.jetbrains.kotlin.jvm")
                id("org.jetbrains.kotlin.plugin.compose")
                id("com.ioc.di")
            }

            dependencies {
                implementation("androidx.compose.runtime:runtime:$version")
                ${dependencies.trim().replace("\n", "\n                ")}
            }

            $extra
            """
        )
    }
}
