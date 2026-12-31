package com.ioc.gradle

import org.gradle.testkit.runner.TaskOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AnchorTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var root: File
    private lateinit var project: Fixture

    @Before
    fun setUp() {
        root = folder.newFolder("anchor")
        project = Fixture(root)
        project.create()
    }

    @Test
    fun `does not depend on method bodies in other modules or on the checkout path`() {
        service("", 1)
        project.compile()
        val initial = anchor(root)
        service("\n\n", 2)
        project.compile()
        assertEquals(initial, anchor(root))
        val clean = folder.newFolder("another", "anchor")
        root.walkTopDown()
            .onEnter { it.name !in listOf("build", ".gradle", ".kotlin") }
            .filter { it.isFile }
            .forEach { it.copyTo(File(clean, it.relativeTo(root).path)) }
        Fixture(clean).compile()

        assertEquals(anchor(root), anchor(clean))
    }

    @Test
    fun `does not recompile app main code after a test change`() {
        project.write("app/src/test/kotlin/Sample.kt", "package fixture.app\n\nclass Sample")
        project.compile()

        project.write("app/src/test/kotlin/Sample.kt", "package fixture.app\n\nclass Sample(val id: Int)")
        val result = project.compile()

        assertEquals(TaskOutcome.UP_TO_DATE, result.task(":app:compileKotlin")?.outcome)
    }

    @Test
    fun `does not parse the classpath again after a source change`() {
        project.write("app/src/main/kotlin/Sample.kt", "package fixture.app\n\nclass Sample")
        project.compile()

        project.write("app/src/main/kotlin/Sample.kt", "package fixture.app\n\nclass Sample(val id: Int)")
        val result = project.compile("--info")

        assertEquals(TaskOutcome.SUCCESS, result.task(":app:generateMainIocGraph")?.outcome)
        assertEquals(emptyList<String>(), result.output.lines().filter { it.endsWith(" with HashAbi") })
    }

    @Test
    fun `follows java sources in a custom directory`() {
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
            }

            sourceSets.main {
                java.srcDir("extra")
            }

            ioc { graph.set(true) }
            """
        )
        project.write("app/extra/Legacy.java", "class Legacy {}")
        project.compile()
        val initial = anchor(root)

        project.write("app/extra/Legacy.java", "class Legacy { int id; }")
        project.compile()

        assertNotEquals(initial, anchor(root))
    }

    @Test
    fun `does not depend on private functions and properties in other modules`() {
        holder("class Holder")
        project.compile()
        val initial = anchor(root)

        holder("class Holder {\n    private val size = 1\n\n    private fun twice(): Int {\n        return size * 2\n    }\n}")
        project.compile()

        assertEquals(initial, anchor(root))
    }

    @Test
    fun `follows constructors and public functions next to private functions`() {
        val hidden = "{\n    private fun hidden() {\n    }\n}"
        val declarations = listOf(
            "class Holder $hidden",
            "class Holder private constructor() $hidden",
            "class Holder(val id: Int) $hidden",
            "class Holder(@com.ioc.Qualifier(\"a\") val id: Int) $hidden",
            "class Holder(@com.ioc.Qualifier(\"b\") val id: Int) $hidden",
            "class Holder(@Of<Int> val id: Int) $hidden",
            "class Holder(@Of<String> val id: Int) $hidden",
            "class Holder(@Of<String> val id: Int) {\n    fun shown() {\n    }\n}"
        )
        val anchors = declarations.map {
            holder(it)
            project.compile()
            return@map anchor(root)
        }

        assertEquals(anchors, anchors.distinct())
    }

    @Test
    fun `does not depend on local delegated properties of private functions`() {
        assertSameAnchor(
            "class Holder {\n    private fun read() {\n    }\n}\n\nprivate fun read() {\n}",
            "class Holder {\n    private fun read() {\n        val x by lazy { 1 }\n        println(x)\n    }\n}" +
                "\n\nprivate fun read() {\n    val y by lazy { 1 }\n    println(y)\n}"
        )
    }

    @Test
    fun `does not depend on private type aliases`() {
        assertSameAnchor(
            "class Holder\n\nfun shown() {\n}",
            "class Holder\n\nfun shown() {\n}\n\nprivate typealias Id = Int"
        )
    }

    private fun assertSameAnchor(before: String, after: String) {
        holder(before)
        project.compile()
        val initial = anchor(root)

        holder(after)
        project.compile()

        assertEquals(initial, anchor(root))
    }

    private fun holder(declaration: String) {
        project.write("data/src/main/kotlin/HolderUse.kt", "package fixture.data\n\nfun use(holder: Holder?) {\n}")
        project.write("data/src/main/kotlin/Holder.kt", "package fixture.data\n\n@com.ioc.Qualifier\nannotation class Of<T>\n\n$declaration")
    }

    private fun service(padding: String, value: Int) {
        project.write(
            "data/src/main/kotlin/Service.kt",
            "package fixture.data\n$padding\nfun service(): Int {\n    return listOf($value).map { it }.single()\n}"
        )
    }

    private fun anchor(root: File): String {
        return File(root, "app/build/generated/ioc/main/IocGraph.kt").readText()
    }
}
