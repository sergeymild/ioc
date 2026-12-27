package com.ioc.gradle

import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.gradle.testkit.runner.TaskOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import java.io.File
import java.net.URLClassLoader

val VERSION: String = System.getProperty("version")

class Fixture(private val root: File) {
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
                    mavenCentral()
                }
            }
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
            org.gradle.jvmargs=-Xmx1g -XX:MaxMetaspaceSize=1g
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
            """,
            "ioc { graph.set(true) }"
        )
        type("data", "Database")
        type("feature", "Feature")
        type("app", "Screen")
    }

    private fun type(module: String, name: String) {
        write("$module/src/main/kotlin/$name.kt", "package fixture.$module\n\nclass $name")
    }

    fun provider(module: String, name: String, dependency: String? = null) {
        val parameter = dependency?.let { "dependency: $it" } ?: ""
        write(
            "$module/src/main/kotlin/$name.kt",
            """
            package fixture.$module

            import com.ioc.Dependency

            class ${name}Value

            @Dependency
            fun $name($parameter): ${name}Value {
                return ${name}Value()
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

    fun compile(logLevel: String = "--quiet"): BuildResult {
        return runner(logLevel).build()
    }

    fun compileTests(): BuildResult {
        return runner("--quiet", ":app:compileTestKotlin", ":feature:compileTestKotlin").build()
    }

    fun testErrors(): List<String> {
        return runner("--quiet", ":app:compileTestKotlin").buildAndFail().output.lines().filter { it.startsWith("e: ") }
    }

    private fun runner(logLevel: String, vararg tasks: String): GradleRunner {
        return GradleRunner.create()
            .withProjectDir(root)
            .withTestKitDir(File(System.getProperty("testKit")))
            .withArguments(":app:compileKotlin", *tasks, logLevel)
    }

    fun run(task: String): BuildResult {
        return runner("--quiet", task).build()
    }

    fun compileAndFail(): BuildResult {
        return runner("--quiet").buildAndFail()
    }

    fun load(name: String, tests: String? = null): Any {
        val test = listOfNotNull(tests).map { "$it/build/classes/kotlin/test" }
        val main = listOf("api", "data", "feature", "app").map { "$it/build/classes/kotlin/main" }
        val classes = (test + main).map { File(root, it).toURI().toURL() }
        val loader = URLClassLoader(classes.toTypedArray(), javaClass.classLoader)
        return loader.loadClass(name).getDeclaredConstructor().newInstance()
    }

    fun report(compilation: String = "app/build/ioc/main"): List<String> {
        return File(root, "$compilation/index.txt").readLines()
    }

    fun assertIncrementalBuild(expected: List<String>, clean: File) {
        val result = compile("--debug")
        if (result.task(":app:compileKotlin")?.outcome == TaskOutcome.SUCCESS) {
            assertTrue(result.output.contains("Incremental compilation completed"))
        }

        val cleanBuild = copy(clean)
        cleanBuild.compile()

        assertEquals(expected.sorted(), cleanBuild.report())
        assertEquals(cleanBuild.report(), report())
    }

    fun assertIncrementalFailure(expected: List<String>, clean: File) {
        assertEquals(expected, errors())
        assertEquals(expected, copy(clean).errors())
    }

    private fun errors(): List<String> {
        return compileAndFail().output.lines().filter { it.startsWith("e: ") }
    }

    fun copy(target: File): Fixture {
        target.deleteRecursively()
        root.walkTopDown()
            .onEnter { it.name !in listOf("build", ".gradle", ".kotlin") }
            .filter { it.isFile }
            .forEach { it.copyTo(File(target, it.relativeTo(root).path)) }
        return Fixture(target)
    }

    private fun module(name: String, dependencies: String, extra: String = "") {
        write(
            "$name/build.gradle.kts",
            """
            plugins {
                `java-library`
                id("org.jetbrains.kotlin.jvm")
                id("com.ioc.di")
            }

            dependencies {
                ${dependencies.trim()}
            }

            $extra
            """
        )
    }
}
