package com.ioc.gradle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GraphTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var project: Fixture

    @Before
    fun setUp() {
        project = Fixture(folder.newFolder("graph"))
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
            "data/src/main/kotlin/UserRepoImpl.kt",
            """
            package fixture.data

            import fixture.api.UserRepo

            class UserRepoImpl(val db: Database) : UserRepo {
                override fun userName(): String {
                    return db.name()
                }
            }
            """
        )
        database("data", "Database", "", "\"user\"")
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
        project.compile()
    }

    @Test
    fun `injects a hidden implementation into a feature class`() {
        assertEquals("user", call("fixture.feature.ProfileScreen", "userName"))
        assertTrue(project.report().contains("ProfileScreen.repo -> UserRepoImpl (fixture.data)"))
    }

    @Test
    fun `rebuilds the graph after a constructor change in a hidden module`() {
        database("data", "Url", "", "\"url\"")
        database("data", "Database", "val url: Url", "url.name()")
        project.compile()
        assertEquals("url", call("fixture.feature.ProfileScreen", "userName"))

        database("data", "Database", "val url: String", "url")
        val output = project.compileAndFail().output
        assertTrue(output, output.contains("Cannot build kotlin.String."))

        database("data", "Database", "", "\"again\"")
        project.compile()
        assertEquals("again", call("fixture.feature.ProfileScreen", "userName"))
    }

    @Test
    fun `rebuilds the graph after a constructor change in the app module`() {
        database("app", "Cache", "", "\"cache\"")
        project.write(
            "app/src/main/kotlin/CacheScreen.kt",
            """
            package fixture.app

            import com.ioc.Inject

            class CacheScreen {
                @Inject
                lateinit var cache: Cache

                fun cacheName(): String {
                    return cache.name()
                }
            }
            """
        )
        project.compile()
        assertEquals("cache", call("fixture.app.CacheScreen", "cacheName"))

        database("app", "Clock", "", "\"clock\"")
        database("app", "Cache", "val clock: Clock", "clock.name()")
        val output = project.compile("--info").output
        assertEquals("clock", call("fixture.app.CacheScreen", "cacheName"))
        assertEquals(
            listOf("ioc :app main: 4 injections, 4 objects -> app/build/ioc/main/Graph.kt"),
            output.lines().filter { it.startsWith("ioc ") }
        )
        assertTrue(output, output.contains("ProfileScreen.repo -> UserRepoImpl (fixture.data)"))
        assertFalse(project.compile("--console=plain").output.contains("ioc :"))
    }

    @Test
    fun `drops an injection after it is removed from a feature class`() {
        project.write("feature/src/main/kotlin/ProfileScreen.kt", "package fixture.feature\n\nclass ProfileScreen")
        project.compile()

        assertEquals(emptyList<String>(), project.report().filter { "ProfileScreen" in it || "UserRepo" in it })
    }

    @Test
    fun `reports a cycle through a field inherited from another module`() {
        project.write(
            "api/src/main/kotlin/Base.kt",
            """
            package fixture.api

            import com.ioc.Inject

            open class Base {
                @Inject
                lateinit var repo: UserRepo
            }
            """
        )
        project.write(
            "data/src/main/kotlin/Database.kt",
            """
            package fixture.data

            import fixture.api.Base

            class Database : Base() {
                fun name(): String {
                    return "user"
                }
            }
            """
        )

        val output = project.compileAndFail().output

        assertTrue(
            output,
            output.contains("Dependency cycle: fixture.data.UserRepoImpl -> fixture.data.Database -> ")
        )
    }

    private fun database(module: String, name: String, parameter: String, value: String) {
        project.write(
            "$module/src/main/kotlin/$name.kt",
            """
            package fixture.$module

            class $name($parameter) {
                fun name(): String {
                    return $value
                }
            }
            """
        )
    }

    private fun call(type: String, method: String): Any {
        val target = project.load(type)
        return target.javaClass.getMethod(method).invoke(target)
    }
}
