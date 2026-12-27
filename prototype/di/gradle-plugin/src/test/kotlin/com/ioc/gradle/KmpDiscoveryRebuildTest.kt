package com.ioc.gradle

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

private const val LINK = ":app:linkDebugExecutableIosSimulatorArm64"
private const val REPOS = "data/src/iosMain/kotlin"

class KmpDiscoveryRebuildTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun `follows a hidden module like a clean build`() {
        follow(false)
    }

    @Test
    fun `follows a hidden module like a clean build with per-file caches`() {
        follow(true)
    }

    private fun follow(cached: Boolean) {
        val project = KmpFixture(folder.newFolder("kmp"))
        project.createPlain()
        if (cached) {
            project.cacheNativeFiles()
        }
        project.build(LINK)
        assertEquals("ios shared\n", project.runExecutable())

        project.plainClass("$REPOS/Added.kt", "AddedRepo", "added")
        val several = listOf(
            "e: Several implementations of fixture.api.UserRepo: fixture.data.AddedRepo, " +
                "fixture.data.PlainRepo. Requested by Greeter.repo. Give all but one a qualifier."
        )
        assertEquals(several, project.errors(LINK))
        assertEquals(several, clean(project).errors(LINK))

        project.delete("$REPOS/iosRepo.kt")
        assertLikeClean(project, "added\n")

        project.delete("$REPOS/Added.kt")
        project.plainClass("$REPOS/Renamed.kt", "RenamedRepo", "renamed")
        assertLikeClean(project, "renamed\n")

        project.delete("$REPOS/Renamed.kt")
        val missing = listOf(
            "e: No implementation of fixture.api.UserRepo. Requested by Greeter.repo. " +
                "Add a class that implements it in a module with the com.ioc.di plugin."
        )
        assertEquals(missing, project.errors(LINK))
        assertEquals(missing, clean(project).errors(LINK))

        project.plainClass("$REPOS/iosRepo.kt", "PlainRepo", "ios shared")
        assertLikeClean(project, "ios shared\n")
    }

    private fun assertLikeClean(project: KmpFixture, output: String) {
        project.build(LINK)
        val clean = clean(project)
        clean.build(LINK)

        assertEquals(graph(clean), graph(project))
        assertEquals(output, project.runExecutable())
        assertEquals(output, clean.runExecutable())
    }

    private fun graph(project: KmpFixture): String {
        val directory = File(project.root, "app/build/ioc/iosSimulatorArm64/main")
        return File(directory, "Graph.kt").readText() + File(directory, "index.txt").readText()
    }

    private fun clean(project: KmpFixture): KmpFixture {
        val copy = folder.newFolder()
        project.root.walk()
            .onEnter { it.name != "build" && it.name != ".gradle" && it.name != ".kotlin" }
            .filter { it.isFile }
            .forEach { it.copyTo(File(copy, it.relativeTo(project.root).path)) }
        return KmpFixture(copy)
    }
}
