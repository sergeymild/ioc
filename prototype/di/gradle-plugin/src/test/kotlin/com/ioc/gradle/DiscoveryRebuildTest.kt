package com.ioc.gradle

import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

private const val SEVERAL = "e: Several implementations of fixture.api.UserRepo: "
private const val REQUESTED = "Requested by Screen.repo."
private const val REPO = "fixture.api.UserRepo {\n    override fun userName() = \"Fake\"\n}"

class DiscoveryRebuildTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var project: Fixture

    private lateinit var root: File

    @Before
    fun setUp() {
        root = folder.newFolder("discovery")
        project = Fixture(root)
        project.create()
        project.write(
            "api/src/main/kotlin/UserRepo.kt",
            """
            package fixture.api

            interface UserRepo {
                fun userName(): String
            }
            """
        )
        project.write(
            "app/src/main/kotlin/Screen.kt",
            """
            package fixture.app

            import com.ioc.Inject
            import fixture.api.UserRepo

            class Screen {
                @Inject
                lateinit var repo: UserRepo

                fun userName(): String {
                    return repo.userName()
                }
            }
            """
        )
    }

    @Test
    fun `follows the implementations of a hidden module`() {
        follow("data")
    }

    @Test
    fun `follows the implementations of a visible module`() {
        follow("feature")
    }

    @Test
    fun `follows the implementations of the graph module`() {
        follow("app")
    }

    @Test
    fun `keeps the graph when a new unrelated class appears`() {
        repo("data", "FirstRepo")
        project.compile()

        project.write(
            "data/src/main/kotlin/Unrelated.kt",
            """
            package fixture.data

            class Unrelated : Runnable {
                override fun run() {
                }
            }
            """
        )

        project.assertIncrementalBuild(listOf("Screen.repo -> FirstRepo (fixture.data)"), folder.newFolder())
    }

    @Test
    fun `follows a module that gets and loses the plugin`() {
        val script = File(root, "data/build.gradle.kts")
        val applied = script.readText()
        val removed = applied.replace("id(\"com.ioc.di\")", "")
        script.writeText(removed)
        repo("data", "FirstRepo")
        repo("app", "AppRepo")
        project.compile()
        assertEquals(listOf("Screen.repo -> AppRepo (fixture.app)"), project.report())

        script.writeText(applied)
        project.assertIncrementalFailure(
            listOf(
                "${SEVERAL}fixture.app.AppRepo, fixture.data.FirstRepo. $REQUESTED Give all but one a qualifier."
            ),
            folder.newFolder()
        )

        project.delete("app/src/main/kotlin/AppRepo.kt")
        assertFollows("data", "FirstRepo")

        script.writeText(removed)
        project.assertIncrementalFailure(
            listOf(
                "e: No implementation of fixture.api.UserRepo. $REQUESTED " +
                    "Add a class that implements it in a module with the com.ioc.di plugin."
            ),
            folder.newFolder()
        )
    }

    @Test
    fun `takes a Kotlin class below a Java class of a hidden module`() {
        underJava("data")
    }

    @Test
    fun `takes a Kotlin class below a Java class of a visible module`() {
        underJava("feature")
    }

    @Test
    fun `takes a Kotlin class below a Java class of the graph module`() {
        underJava("app")
    }

    @Test
    fun `keeps a class with a dollar in the name of the graph module`() {
        project.write(
            "app/src/main/kotlin/DollarRepo.kt",
            """
            package fixture.app

            import fixture.api.UserRepo

            class `Video${'$'}Repo` : UserRepo {
                override fun userName(): String {
                    return "Video"
                }
            }
            """
        )
        project.compile()

        project.write("app/src/main/kotlin/Unrelated.kt", "package fixture.app\n\nclass Unrelated")

        assertFollows("app", "Video${'$'}Repo", run = false)
    }

    private fun underJava(module: String) {
        project.write(
            "$module/src/main/java/fixture/$module/BaseRepo.java",
            """
            package fixture.$module;

            public abstract class BaseRepo implements fixture.api.UserRepo {
            }
            """
        )
        project.write(
            "$module/src/main/java/fixture/$module/PlainRepo.java",
            """
            package fixture.$module;

            public class PlainRepo implements fixture.api.UserRepo {
                @Override
                public String userName() {
                    return "Plain";
                }
            }
            """
        )
        project.write(
            "$module/src/main/kotlin/RealRepo.kt",
            """
            package fixture.$module

            class RealRepo : BaseRepo() {
                override fun userName(): String {
                    return "RealRepo"
                }
            }
            """
        )
        project.compile()
        assertEquals(listOf("Screen.repo -> RealRepo (fixture.$module)"), project.report())

        project.write("app/src/main/kotlin/Unrelated.kt", "package fixture.app\n\nclass Unrelated")

        assertFollows(module, "RealRepo", run = false)
    }

    @Test
    fun `takes the fakes of test fixtures`() {
        val script = File(root, "app/build.gradle.kts")
        script.writeText(script.readText().replace("`java-library`", "`java-library`\n    `java-test-fixtures`"))
        script.appendText("\ndependencies { testFixturesImplementation(project(\":api\")) }\n")
        repo("app", "RealRepo")
        project.write("app/src/testFixtures/kotlin/FakeRepo.kt", "package fixture.fake\n\nclass FakeRepo : ${REPO}")
        project.write("app/src/test/kotlin/ScreenTest.kt", "package fixture.app\n\nclass ScreenTest")

        project.compileTests()

        assertEquals(listOf("Screen.repo -> RealRepo (fixture.app)"), project.report())
        assertEquals(
            listOf("Screen.repo -> FakeRepo (fixture.fake), replaces RealRepo"),
            project.report("app/build/ioc/test")
        )

        project.write("app/src/test/kotlin/OwnRepo.kt", "package fixture.app\n\nclass OwnRepo : ${REPO}")

        assertEquals(
            listOf(
                "${SEVERAL}fixture.app.OwnRepo, fixture.fake.FakeRepo. $REQUESTED " +
                    "These classes of the test sources compete to be the fake. " +
                    "Make the helpers private or anonymous, or give all but one a qualifier."
            ),
            project.testErrors()
        )

        project.delete("app/src/test/kotlin/OwnRepo.kt")
        project.delete("app/src/testFixtures/kotlin/FakeRepo.kt")
        project.compileTests()

        assertEquals(listOf("Screen.repo -> RealRepo (fixture.app)"), project.report("app/build/ioc/test"))
    }

    @Test
    fun `takes the providers of test fixtures`() {
        val script = File(root, "app/build.gradle.kts")
        script.writeText(script.readText().replace("`java-library`", "`java-library`\n    `java-test-fixtures`"))
        script.appendText("\ndependencies { testFixturesImplementation(project(\":api\")) }\n")
        provider("main", "RealRepo")
        provider("testFixtures", "FakeRepo")
        project.write("app/src/test/kotlin/ScreenTest.kt", "package fixture.app\n\nclass ScreenTest")

        project.compileTests()

        assertEquals(listOf("Screen.repo -> repo() (fixture.app)"), project.report())
        assertEquals(
            listOf("Screen.repo -> repo() (fixture.app), replaces repo()", "unused: repo() (fixture.app)"),
            project.report("app/build/ioc/test")
        )

        project.write(
            "app/src/test/kotlin/OwnRepo.kt",
            "package fixture.app\n\n@com.ioc.Dependency\nfun own(): fixture.api.UserRepo = FakeRepo()"
        )

        assertEquals(
            listOf(
                "${SEVERAL}fixture.app.own(), fixture.app.repo(). $REQUESTED Give all but one a qualifier."
            ),
            project.testErrors()
        )
    }

    private fun provider(sourceSet: String, name: String) {
        project.write(
            "app/src/$sourceSet/kotlin/$name.kt",
            "package fixture.app\n\nclass $name : ${REPO}\n\n" +
                "@com.ioc.Dependency\nfun repo(): fixture.api.UserRepo = $name()"
        )
    }

    @Test
    fun `takes the fakes of the test fixtures of another module`() {
        File(root, "data/build.gradle.kts").apply {
            writeText(readText().replace("`java-library`", "`java-library`\n    `java-test-fixtures`"))
            appendText("\ndependencies { testFixturesImplementation(project(\":api\")) }\n")
        }
        File(root, "app/build.gradle.kts")
            .appendText("\ndependencies { testImplementation(testFixtures(project(\":data\"))) }\n")
        repo("feature", "RealRepo")
        project.write("data/src/testFixtures/kotlin/FakeRepo.kt", "package fixture.fake\n\nclass FakeRepo : ${REPO}")
        project.write("app/src/test/kotlin/ScreenTest.kt", "package fixture.app\n\nclass ScreenTest")

        project.compileTests()

        assertEquals(
            listOf("Screen.repo -> FakeRepo (fixture.fake), replaces RealRepo"),
            project.report("app/build/ioc/test")
        )
    }

    @Test
    fun `follows the changes of a class of a hidden module`() {
        change("data")
    }

    @Test
    fun `follows the changes of a class of a visible module`() {
        change("feature")
    }

    @Test
    fun `follows the changes of a class of the graph module`() {
        change("app")
    }

    @Test
    fun `follows a fake that appears in the tests and goes`() {
        repo("app", "RealRepo")
        project.write("app/src/test/kotlin/ScreenTest.kt", "package fixture.app\n\nclass ScreenTest")
        project.compileTests()

        project.write("app/src/test/kotlin/FakeRepo.kt", "package fixture.app\n\nclass FakeRepo : ${REPO}")
        assertTestsFollow("Screen.repo -> FakeRepo (fixture.app), replaces RealRepo")

        project.delete("app/src/test/kotlin/FakeRepo.kt")
        assertTestsFollow("Screen.repo -> RealRepo (fixture.app)")
    }

    private fun assertTestsFollow(expected: String) {
        project.compileTests()
        assertEquals(listOf(expected), project.report("app/build/ioc/test"))

        val clean = project.copy(folder.newFolder())
        clean.compileTests()
        assertEquals(listOf(expected), clean.report("app/build/ioc/test"))
    }

    private fun change(module: String) {
        repo(module, "FirstRepo")
        second(module, "@com.ioc.Qualifier(\"second\")\nclass SecondRepo : ${REPO}")
        project.compile()
        assertEquals(listOf("Screen.repo -> FirstRepo (fixture.$module)"), project.report())

        val several = "${SEVERAL}fixture.$module.FirstRepo, fixture.$module.SecondRepo. $REQUESTED " +
            "Give all but one a qualifier."
        val variants = listOf(
            "class SecondRepo : ${REPO}" to false,
            "private class SecondRepo : ${REPO}" to true,
            "class SecondRepo : ${REPO}" to false,
            "class SecondRepo private constructor() : ${REPO}" to true,
            "class SecondRepo : ${REPO}" to false,
            "class SecondRepo" to true,
            "abstract class Base : ${REPO}\n\nclass SecondRepo : Base()" to false,
            "abstract class Base\n\nclass SecondRepo : Base()" to true
        )
        for ((code, built) in variants) {
            second(module, code)
            if (built) {
                assertFollows(module, "FirstRepo")
            } else {
                project.assertIncrementalFailure(listOf(several), folder.newFolder())
            }
        }
    }

    private fun second(module: String, code: String) {
        project.write("$module/src/main/kotlin/SecondRepo.kt", "package fixture.$module\n\n$code")
    }

    private fun follow(module: String) {
        repo(module, "FirstRepo")
        project.compile()
        assertEquals("FirstRepo", userName())

        repo(module, "SecondRepo")
        project.assertIncrementalFailure(
            listOf(
                "${SEVERAL}fixture.$module.FirstRepo, fixture.$module.SecondRepo. $REQUESTED " +
                    "Give all but one a qualifier."
            ),
            folder.newFolder()
        )

        project.delete("$module/src/main/kotlin/FirstRepo.kt")
        assertFollows(module, "SecondRepo")

        project.delete("$module/src/main/kotlin/SecondRepo.kt")
        repo(module, "RenamedRepo")
        assertFollows(module, "RenamedRepo")

        project.delete("$module/src/main/kotlin/RenamedRepo.kt")
        project.assertIncrementalFailure(
            listOf(
                "e: No implementation of fixture.api.UserRepo. $REQUESTED " +
                    "Add a class that implements it in a module with the com.ioc.di plugin."
            ),
            folder.newFolder()
        )
    }

    private fun assertFollows(module: String, name: String, run: Boolean = true) {
        project.assertIncrementalBuild(listOf("Screen.repo -> $name (fixture.$module)"), folder.newFolder())
        if (run) {
            assertEquals(name, userName())
        }
    }

    private fun repo(module: String, name: String) {
        project.write(
            "$module/src/main/kotlin/$name.kt",
            """
            package fixture.$module

            import fixture.api.UserRepo

            class $name : UserRepo {
                override fun userName(): String {
                    return "$name"
                }
            }
            """
        )
    }

    private fun userName(): Any {
        val screen = project.load("fixture.app.Screen")
        return screen.javaClass.getMethod("userName").invoke(screen)
    }
}
