package com.ioc.gradle

import org.junit.Test

class AppModuleTest : ModuleTest("app") {
    @Test
    fun `removes every provider`() {
        project.delete("app/src/main/kotlin/Screen.kt")
        project.delete("feature/src/main/kotlin/Feature.kt")
        project.delete("data/src/main/kotlin/Database.kt")

        check(emptyList())
    }
}
