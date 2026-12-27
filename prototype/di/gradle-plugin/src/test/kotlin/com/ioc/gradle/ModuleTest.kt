package com.ioc.gradle

import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

abstract class ModuleTest(private val module: String) {
    @get:Rule
    val folder = TemporaryFolder()

    protected lateinit var project: Fixture

    private val initial = listOf(
        entry("data", "Database"),
        entry("feature", "Feature"),
        entry("app", "Screen")
    )

    @Before
    fun setUp() {
        project = Fixture(folder.newFolder("incremental"))
        project.create()
        project.provider("data", "Database")
        project.provider("feature", "Feature")
        project.provider("app", "Screen")
        project.compile()
        check(initial)
    }

    @Test
    fun `adds, removes and changes a provider`() {
        val source = "$module/src/main/kotlin/Added.kt"
        val added = initial + entry(module, "Added")

        project.provider(module, "Added")
        check(added)

        project.delete(source)
        check(initial)

        project.provider(module, "Added")
        check(added)

        project.provider(module, "Added", "String")
        check(initial + entry(module, "Added", "kotlin.String"))

        project.provider(module, "Added", "Int")
        check(initial + entry(module, "Added", "kotlin.Int"))

        project.write(source, "package fixture.$module\n\nclass Added")
        check(initial)

        project.provider(module, "Added")
        check(added)
    }

    protected fun check(expected: List<String>) {
        project.assertIncrementalBuild(expected, folder.root.resolve("clean"))
    }

    private fun entry(module: String, name: String, dependency: String = ""): String {
        return "unused: $name($dependency) (fixture.$module)"
    }
}
