package com.ioc.gradle

import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.TaskOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

private const val REQUESTED = "Requested by Screen.repo."
private const val SEVERAL = "e: Several implementations of fixture.api.Repo: "
private const val QUALIFY = "Give all but one a qualifier."
private const val MISSING = "Add a class that implements it in a module with the com.ioc.di plugin."

class ReachRebuildTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var project: Fixture

    private lateinit var root: File

    @Before
    fun setUp() {
        root = folder.newFolder("reach")
        project = Fixture(root)
        project.create()
        project.write("api/src/main/kotlin/Repo.kt", "package fixture.api\n\ninterface Repo")
        screen("fixture.api.Repo")
    }

    @Test
    fun `does not recompile app after a new class that nothing reaches`() {
        source("data", "First", "class First : fixture.api.Repo")
        project.compile()

        source("data", "Unused", "class Unused\n\ndata class Value(val id: Int)")
        source("feature", "Extra", "class Extra {\n    fun value(): Int {\n        return 1\n    }\n}")
        val result = project.compile("--debug")

        assertEquals(TaskOutcome.SUCCESS, result.task(":app:hashMainIocClasses")?.outcome)
        assertEquals(TaskOutcome.UP_TO_DATE, result.task(":app:generateMainIocGraph")?.outcome)
        assertEquals(emptyList<String>(), recompiled(result))

        source("data", "First", "class First(val name: Name) : fixture.api.Repo\n\nclass Name")

        assertTrue("app/build/generated/ioc/main/IocGraph.kt" in recompiled(project.compile("--debug")))
    }

    @Test
    fun `takes a new implementation below an interface`() {
        source("api", "Middle", "interface Middle : Repo")
        source("data", "First", "class First : fixture.api.Middle")

        assertSecond("data", "class Second : fixture.api.Middle")
    }

    @Test
    fun `takes a new implementation below a generic class`() {
        source("api", "Base", "abstract class Base<T> : Repo")
        source("data", "First", "class First : fixture.api.Base<String>()")

        assertSecond("data", "class Second : fixture.api.Base<Int>()")
    }

    @Test
    fun `takes a new nested implementation`() {
        source("data", "First", "class First : fixture.api.Repo")

        assertSecond("data", "class Holder {\n    class Second : fixture.api.Repo\n}", "Holder.Second")
    }

    @Test
    fun `takes a new implementation below a class of the JDK`() {
        screen("Runnable")
        source("data", "First", "abstract class Base : java.util.TimerTask()\n\n" + task("First : Base()"))
        project.compile()
        assertEquals(listOf("Screen.repo -> First (fixture.data)"), project.report())

        source("data", "Second", task("Second : Base()"))

        project.assertIncrementalFailure(
            listOf(
                "e: Several implementations of java.lang.Runnable: fixture.data.First, fixture.data.Second. " +
                    "$REQUESTED $QUALIFY"
            ),
            folder.newFolder()
        )
    }

    @Test
    fun `follows an implementation that becomes abstract and private`() {
        source("data", "First", "class First : fixture.api.Repo")
        source("data", "Second", "class Second : fixture.api.Repo")
        project.assertIncrementalFailure(
            listOf("${SEVERAL}fixture.data.First, fixture.data.Second. $REQUESTED $QUALIFY"),
            folder.newFolder()
        )

        source("data", "Second", "abstract class Second : fixture.api.Repo")

        assertGraph("Screen.repo -> First (fixture.data)")

        source("data", "First", "private class First : fixture.api.Repo")

        project.assertIncrementalFailure(
            listOf(
                "e: No implementation of fixture.api.Repo. $REQUESTED fixture.data.First is not public or internal. " +
                    "Change it or return an implementation from a @Dependency property or function " +
                    "of type fixture.api.Repo."
            ),
            folder.newFolder()
        )
    }

    @Test
    fun `follows a removed implementation`() {
        source("data", "First", "class First : fixture.api.Repo")
        project.compile()

        project.delete("data/src/main/kotlin/First.kt")

        project.assertIncrementalFailure(
            listOf("e: No implementation of fixture.api.Repo. $REQUESTED $MISSING"),
            folder.newFolder()
        )
    }

    @Test
    fun `follows a typealias that moves to another class`() {
        source("data", "Stores", "class FirstStore\n\nclass SecondStore")
        source("data", "Store", "typealias Store = FirstStore")
        File(root, "app/build.gradle.kts").appendText("\ndependencies { implementation(project(\":data\")) }\n")
        screen("fixture.data.Store")
        project.compile()
        assertEquals(listOf("Screen.repo -> FirstStore (fixture.data)"), project.report())

        source("data", "Store", "typealias Store = SecondStore")

        assertGraph("Screen.repo -> SecondStore (fixture.data)")
    }

    @Test
    fun `follows a typealias of a multifile class`() {
        assertAlias("@file:JvmMultifileClass\n@file:JvmName(\"Aliases\")")

        source("data", "Extra", "class Unused")
        project.write("data/src/main/kotlin/Store.kt", alias("@file:JvmMultifileClass\n@file:JvmName(\"Aliases\")", 2))
        val result = project.compile("--debug")

        assertEquals(TaskOutcome.UP_TO_DATE, result.task(":app:generateMainIocGraph")?.outcome)
    }

    @Test
    fun `follows a typealias of a synthetic file`() {
        assertAlias("@file:JvmSynthetic")
    }

    @Test
    fun `ignores the types of private functions of a file`() {
        assertPrivateIgnored("")
    }

    @Test
    fun `ignores the types of private functions of a multifile class`() {
        assertPrivateIgnored("@file:JvmMultifileClass\n@file:JvmName(\"Aliases\")\n\n")
    }

    @Test
    fun `takes an enum only through an interface of the project`() {
        source("data", "First", "class First : fixture.api.Repo")
        project.compile()

        source("data", "Color", "enum class Color {\n    RED\n}")
        val unused = project.compile("--debug")

        assertEquals(TaskOutcome.UP_TO_DATE, unused.task(":app:generateMainIocGraph")?.outcome)

        source("data", "Second", "enum class Second : fixture.api.Repo {\n    ONE\n}")
        val implementation = project.compile("--debug")

        assertEquals(TaskOutcome.SUCCESS, implementation.task(":app:generateMainIocGraph")?.outcome)
        assertGraph("Screen.repo -> First (fixture.data)")
    }

    @Test
    fun `follows a constructor of a class that only another class names`() {
        source("data", "Chain", "class Leaf\n\nclass Middle(val leaf: Leaf)\n\nclass Added")
        source("data", "First", "class First(val middle: Middle) : fixture.api.Repo")
        project.compile()

        source("data", "Chain", "class Leaf(val added: Added)\n\nclass Middle(val leaf: Leaf)\n\nclass Added")

        assertGraph(
            "First.middle -> Middle (fixture.data)",
            "Leaf.added -> Added (fixture.data)",
            "Middle.leaf -> Leaf (fixture.data)",
            "Screen.repo -> First (fixture.data)"
        )
    }

    @Test
    fun `follows a new provider of a library`() {
        source("data", "First", "class First : fixture.api.Repo")
        project.compile()

        source(
            "data",
            "Provided",
            "class Provided : fixture.api.Repo\n\n@com.ioc.Dependency\nfun repo(): fixture.api.Repo = Provided()"
        )

        assertGraph("Screen.repo -> repo() (fixture.data)")
    }

    private fun assertAlias(annotations: String) {
        source("data", "Chain", "class FirstStore(val leaf: Leaf)\n\nclass Name")
        source("data", "Leaf", "class Leaf")
        project.write("data/src/main/kotlin/Store.kt", alias(annotations, 1))
        File(root, "app/build.gradle.kts").appendText("\ndependencies { implementation(project(\":data\")) }\n")
        screen("fixture.data.Store")
        project.compile()
        assertEquals(
            listOf("FirstStore.leaf -> Leaf (fixture.data)", "Screen.repo -> FirstStore (fixture.data)"),
            project.report()
        )

        source("data", "Leaf", "class Leaf(val name: Name)")

        assertGraph(
            "FirstStore.leaf -> Leaf (fixture.data)",
            "Leaf.name -> Name (fixture.data)",
            "Screen.repo -> FirstStore (fixture.data)"
        )
    }

    private fun assertPrivateIgnored(annotations: String) {
        source("data", "First", "class First : fixture.api.Repo")
        source("data", "Hidden", "class Hidden")
        val file = "${annotations}package fixture.data\n\nfun shown() {\n}"
        project.write("data/src/main/kotlin/Functions.kt", file)
        project.compile()

        val hidden = "private fun hidden(): Hidden {\n    return Hidden()\n}"
        project.write("data/src/main/kotlin/Functions.kt", "$file\n\n$hidden")
        val added = project.compile("--debug")

        assertEquals(TaskOutcome.UP_TO_DATE, added.task(":app:generateMainIocGraph")?.outcome)

        source("data", "Hidden", "class Hidden(val id: Int = 0)")
        val changed = project.compile("--debug")

        assertEquals(TaskOutcome.UP_TO_DATE, changed.task(":app:generateMainIocGraph")?.outcome)
    }

    private fun alias(annotations: String, value: Int): String {
        return "$annotations\n\npackage fixture.data\n\ntypealias Store = FirstStore\n\n" +
            "fun store(): Int {\n    return hidden$value()\n}\n\nprivate fun hidden$value(): Int {\n    return 1\n}"
    }

    private fun recompiled(result: BuildResult): List<String> {
        return result.output.lines()
            .flatMap { it.substringAfter("compile iteration: ", "").split(", ") }
            .filter { it.startsWith("app/") }
    }

    private fun assertSecond(module: String, declaration: String, name: String = "Second") {
        project.compile()
        assertEquals(listOf("Screen.repo -> First (fixture.data)"), project.report())

        source(module, "Second", declaration)

        project.assertIncrementalFailure(
            listOf("${SEVERAL}fixture.data.First, fixture.$module.$name. $REQUESTED $QUALIFY"),
            folder.newFolder()
        )
    }

    private fun assertGraph(vararg expected: String) {
        project.assertIncrementalBuild(expected.toList(), folder.newFolder())
    }

    private fun task(declaration: String): String {
        return "class $declaration {\n    override fun run() {\n    }\n}"
    }

    private fun source(module: String, name: String, declarations: String) {
        project.write("$module/src/main/kotlin/$name.kt", "package fixture.$module\n\n$declarations")
    }

    private fun screen(type: String) {
        source(
            "app",
            "Screen",
            "class Screen {\n    @com.ioc.Inject\n    lateinit var repo: $type\n}"
        )
    }
}
