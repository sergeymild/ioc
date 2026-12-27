package com.ioc.gradle

import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.junit.Assume.assumeTrue
import java.io.File

private const val EXECUTABLE = "app/build/bin/iosSimulatorArm64/debugExecutable/app.kexe"

class KmpFixture(val root: File) {
    private val device = System.getProperty("iosDevice")
    private var environment = emptyMap<String, String>()

    fun runFromXcode() {
        environment = mapOf(
            "CONFIGURATION" to "Debug",
            "SDK_NAME" to "iphonesimulator",
            "ARCHS" to "arm64",
            "TARGET_BUILD_DIR" to File(root, "xcode").path,
            "BUILT_PRODUCTS_DIR" to File(root, "xcode").path,
            "FRAMEWORKS_FOLDER_PATH" to "Frameworks"
        )
    }

    fun create() {
        val repo = System.getProperty("repo")
        val kotlinVersion = System.getProperty("kotlinVersion")
        write(
            "settings.gradle.kts",
            """
            dependencyResolutionManagement {
                repositories {
                    maven(url = "$repo")
                    maven(url = uri("libs"))
                    google()
                    mavenCentral()
                }
            }
            rootProject.name = "fixture"
            include(":api", ":data", ":wiring", ":feature", ":app")
            """
        )
        write(
            "build.gradle.kts",
            """
            buildscript {
                repositories {
                    maven(url = "$repo")
                    mavenCentral()
                }
                dependencies {
                    classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:$kotlinVersion")
                    classpath("com.ioc:gradle-plugin:$VERSION")
                }
            }
            """
        )
        write(
            "gradle.properties",
            """
            org.gradle.parallel=true
            org.gradle.jvmargs=-Xmx2g -XX:MaxMetaspaceSize=1g
            org.gradle.configuration-cache=true
            org.gradle.vfs.watch=false
            kotlin.compiler.execution.strategy=in-process
            """
        )
        module("api", "")
        module("data", "implementation(project(\":api\"))")
        module("wiring", "implementation(project(\":data\"))")
        module("feature", "api(project(\":api\"))")
        module(
            "app",
            """
            implementation(project(":feature"))
            implementation(project(":wiring"))
            """
        )
        sources()
    }

    fun rename(name: String) {
        val settings = File(root, "settings.gradle.kts")
        settings.writeText(settings.readText().replace("\"fixture\"", "\"$name\""))
    }

    fun cacheNativeFiles() {
        File(root, "gradle.properties").appendText("kotlin.incremental.native=true\n")
    }

    fun module(name: String, dependencies: String, extra: String = "") {
        val binaries = if (name != "app") "" else "binaries.executable { entryPoint = \"fixture.app.main\" }"
        write(
            "$name/build.gradle.kts",
            """
            import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest

            plugins {
                id("org.jetbrains.kotlin.multiplatform")
                id("com.ioc.di")
            }

            kotlin {
                jvm()
                iosSimulatorArm64 {
                    $binaries
                }
                sourceSets {
                    commonMain.dependencies {
                        ${dependencies.trim()}
                    }
                    commonTest.dependencies {
                        implementation(kotlin("test"))
                    }
                }
            }

            tasks.withType<KotlinNativeSimulatorTest>().configureEach {
                standalone.set(false)
                device.set("$device")
            }

            $extra
            """
        )
    }

    private fun sources() {
        write(
            "api/src/commonMain/kotlin/UserRepo.kt",
            """
            package fixture.api

            interface UserRepo {
                fun name(): String
            }
            """
        )
        write(
            "feature/src/commonMain/kotlin/Greeter.kt",
            """
            package fixture.feature

            import com.ioc.Inject
            import fixture.api.UserRepo

            class Greeter {
                @Inject
                lateinit var repo: UserRepo

                fun greet(): String {
                    return repo.name()
                }
            }
            """
        )
        write(
            "data/src/commonMain/kotlin/Names.kt",
            """
            package fixture.data

            import com.ioc.Singleton

            @Singleton
            class Names {
                val shared = "shared"
            }
            """
        )
        repo("jvm", "Jvm")
        repo("ios", "Ios")
        write(
            "app/src/iosMain/kotlin/Main.kt",
            """
            package fixture.app

            import fixture.feature.Greeter

            fun main() {
                println(Greeter().greet())
            }
            """
        )
        platformTest("jvm")
        platformTest("ios")
    }

    fun repo(source: String, platform: String) {
        write(
            "data/src/${source}Main/kotlin/${platform}UserRepo.kt",
            """
            package fixture.data

            import com.ioc.Dependency
            import fixture.api.UserRepo

            class ${platform}UserRepo(val names: Names) : UserRepo {
                override fun name(): String {
                    return "$source " + names.shared
                }
            }
            """
        )
    }

    private fun platformTest(source: String) {
        write(
            "app/src/${source}Test/kotlin/PlatformTest.kt",
            """
            package fixture.app

            import fixture.feature.Greeter
            import kotlin.test.Test
            import kotlin.test.assertEquals

            class PlatformTest {
                @Test
                fun greets() {
                    assertEquals("$source shared", Greeter().greet())
                }
            }
            """
        )
    }

    fun write(path: String, content: String) {
        val file = File(root, path)
        file.parentFile.mkdirs()
        file.writeText(content.trimIndent() + "\n")
    }

    fun delete(path: String) {
        check(File(root, path).delete())
    }

    fun build(vararg tasks: String): BuildResult {
        return runner(*tasks).build()
    }

    fun buildAndFail(vararg tasks: String): BuildResult {
        return runner(*tasks).buildAndFail()
    }

    fun runExecutable(): String {
        assumeTrue("needs -PiosDevice", device.isNotEmpty())
        val process = ProcessBuilder("xcrun", "simctl", "spawn", device, File(root, EXECUTABLE).path)
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader().readText()
        process.waitFor()
        return output
    }

    fun testOnSimulator(module: String = "app") {
        assumeTrue("needs -PiosDevice", device.isNotEmpty())
        build(":$module:iosSimulatorArm64Test")
    }

    fun passedOnSimulator(module: String = "app"): List<String> {
        return File(root, "$module/build/test-results/iosSimulatorArm64Test").listFiles().orEmpty()
            .filter { it.extension == "xml" }
            .flatMap { file ->
                val cases = Regex("<testcase name=\"([^\"\\[]+)[^\"]*\" classname=\"([^\"]+)\"[^>]*?(/>|>\\s*</testcase>)")
                return@flatMap cases.findAll(file.readText()).map { "${it.groupValues[2]}.${it.groupValues[1]}" }
            }
            .sorted()
    }

    fun report(compilation: String = "app/build/ioc/iosSimulatorArm64/main"): List<String> {
        return File(root, "$compilation/index.txt").readLines()
    }

    private fun runner(vararg tasks: String): GradleRunner {
        return GradleRunner.create()
            .withEnvironment(System.getenv() + environment)
            .withProjectDir(root)
            .withTestKitDir(File(System.getProperty("testKit")))
            .withArguments(*tasks, "--quiet", "--max-workers=4")
    }
}
