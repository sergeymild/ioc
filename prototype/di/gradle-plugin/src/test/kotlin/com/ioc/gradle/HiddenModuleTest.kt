package com.ioc.gradle

import org.gradle.testkit.runner.TaskOutcome
import org.junit.Assert.assertEquals
import org.junit.Test

class HiddenModuleTest : ModuleTest("data") {
    @Test
    fun `does not recompile app after a method body change`() {
        val source = "data/src/main/kotlin/Service.kt"
        project.write(source, "package fixture.data\n\nfun service(): Int {\n    return 1\n}")
        project.compile()

        project.write(source, "package fixture.data\n\nfun service(): Int {\n    return 2\n}")
        val result = project.compile()

        assertEquals(TaskOutcome.SUCCESS, result.task(":data:compileKotlin")?.outcome)
        assertEquals(TaskOutcome.UP_TO_DATE, result.task(":app:compileKotlin")?.outcome)
    }
}
