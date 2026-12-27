package com.ioc.gradle

import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class QualifierRebuildTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var project: Fixture

    @Before
    fun setUp() {
        project = Fixture(folder.newFolder("qualifiers"))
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
            "feature/src/main/kotlin/ProfileScreen.kt",
            """
            package fixture.feature

            import com.ioc.Inject
            import fixture.api.UserRepo

            class ProfileScreen {
                @Inject
                lateinit var repo: UserRepo

                fun userName(): String {
                    return repo.userName()
                }
            }
            """
        )
        sources("First", "Second")
    }

    @Test
    fun `follows a property qualifier of a hidden constructor property`() {
        assertFollows { repo("PROPERTY", "(@$it val source: Source)", "") }
    }

    @Test
    fun `follows a field qualifier of a hidden constructor property`() {
        assertFollows { repo("FIELD", "(@$it val source: Source)", "") }
    }

    @Test
    fun `follows a property qualifier of a hidden private constructor property`() {
        assertFollows { repo("PROPERTY", "(@$it private val source: Source)", "") }
    }

    @Test
    fun `follows a field qualifier of a hidden private constructor property`() {
        assertFollows { repo("FIELD", "(@$it private val source: Source)", "") }
    }

    @Test
    fun `follows a qualifier of a hidden injected field`() {
        assertFollows { repo("FIELD", "", "@Inject @$it lateinit var source: Source") }
    }

    @Test
    fun `follows a qualifier of a hidden implementation`() {
        repo("PROPERTY", "(@First val source: Source)", "")
        project.compile()
        assertEquals("first", userName())

        sources("Second", "First")
        project.compile()

        assertEquals("second", userName())
    }

    private fun assertFollows(write: (String) -> Unit) {
        write("First")
        project.compile()
        assertEquals("first", userName())

        write("Second")
        project.compile()

        assertEquals("second", userName())
    }

    private fun sources(first: String, second: String) {
        project.write(
            "data/src/main/kotlin/Sources.kt",
            """
            package fixture.data

            interface Source {
                fun name(): String
            }

            @$first
            class FirstSource : Source {
                override fun name(): String {
                    return "first"
                }
            }

            @$second
            class SecondSource : Source {
                override fun name(): String {
                    return "second"
                }
            }
            """
        )
    }

    private fun repo(target: String, parameters: String, body: String) {
        project.write(
            "data/src/main/kotlin/UserRepoImpl.kt",
            """
            package fixture.data

            import com.ioc.Inject
            import com.ioc.Qualifier
            import fixture.api.UserRepo

            @Target(AnnotationTarget.CLASS, AnnotationTarget.$target)
            @Qualifier
            annotation class First

            @Target(AnnotationTarget.CLASS, AnnotationTarget.$target)
            @Qualifier
            annotation class Second

            class UserRepoImpl$parameters : UserRepo {
                $body

                override fun userName(): String {
                    return source.name()
                }
            }
            """
        )
    }

    private fun userName(): Any {
        val screen = project.load("fixture.feature.ProfileScreen")
        return screen.javaClass.getMethod("userName").invoke(screen)
    }
}
