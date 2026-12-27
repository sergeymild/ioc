@file:OptIn(ExperimentalCompilerApi::class)

package com.ioc.compiler

import com.tschuchort.compiletesting.JvmCompilationResult
import com.tschuchort.compiletesting.KotlinCompilation
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.net.URLClassLoader

private const val URLS = """
    @Qualifier
    annotation class Url

    @Qualifier
    annotation class Other

    object Counter {
        @JvmField
        var calls = 0
    }
"""

class ProviderTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun build(code: String, test: Boolean = false): JvmCompilationResult {
        return compile(URLS.trimIndent() + "\n" + code.trimIndent(), folder.root, test)
    }

    private fun errors(result: JvmCompilationResult): List<String> {
        return result.messages.lines().filter { it.startsWith("e: ") }
    }

    private fun assertError(expected: String, code: String) {
        val result = build(code)

        assertEquals(result.messages, KotlinCompilation.ExitCode.COMPILATION_ERROR, result.exitCode)
        assertEquals(result.messages, listOf("e: $expected"), errors(result))
    }

    private fun JvmCompilationResult.calls(): Any {
        return classLoader.loadClass("test.Counter").getField("calls").get(null)
    }

    private fun Any.lazyValue(name: String): Any? {
        return (read(name) as Lazy<*>).value
    }

    private fun report(): String {
        return File(folder.root, "report.txt").readText()
    }

    @Test
    fun `calls a function with resolved parameters for every request`() {
        val result = build(
            """
            class Client(val url: String, val other: Lazy<String>, val database: Database)

            class Database

            @Dependency
            @Url
            fun url() = "https://example.com/"

            @Dependency
            @Other
            fun other(): String {
                Counter.calls++
                return "other"
            }

            @Dependency
            fun client(@Url url: String, @Other other: Lazy<String>, database: Database) =
                Client(url, other, database)

            class Screen {
                @Inject
                lateinit var first: Client

                @Inject
                lateinit var second: Client
            }
            """
        )

        val screen = result.create("Screen")

        assertNotSame(screen.read("first"), screen.read("second"))
        assertEquals("https://example.com/", screen.read("first").read("url"))
        assertEquals(0, result.calls())
        assertEquals("other", screen.read("first").lazyValue("other"))
        assertEquals(1, result.calls())
    }

    @Test
    fun `builds a third party type with an inferred type`() {
        val result = build(
            """
            @Dependency
            @Url
            fun id() = java.util.UUID.fromString("00000000-0000-0000-0000-000000000001")

            @Dependency
            fun folder() = org.junit.rules.TemporaryFolder()

            class Screen {
                @Inject
                @Url
                lateinit var id: java.util.UUID

                @Inject
                lateinit var folder: org.junit.rules.TemporaryFolder
            }
            """
        )

        val screen = result.create("Screen")

        assertEquals("00000000-0000-0000-0000-000000000001", screen.read("id").toString())
        assertEquals("org.junit.rules.TemporaryFolder", screen.read("folder").javaClass.name)
    }

    @Test
    fun `reads a property for every request`() {
        val result = build(
            """
            @Dependency
            @Url
            val url: String
                get() = "url " + Counter.calls++

            class Screen {
                @Inject
                @Url
                lateinit var first: String

                @Inject
                @Url
                lateinit var lazy: Lazy<String>
            }
            """
        )

        val screen = result.create("Screen")

        assertEquals("url 0", screen.read("first"))
        assertEquals("url 1", screen.lazyValue("lazy"))
        assertEquals("url 2", result.create("Screen").read("first"))
    }

    @Test
    fun `gives primitives and value types with a qualifier`() {
        val result = build(
            """
            @Dependency
            @Url
            val timeout = 30

            @Dependency
            @Url
            const val RETRY = true

            @Dependency
            @Other
            @JvmField
            val port = 80L

            @Dependency
            @Singleton
            @Other
            fun ratio() = 0.5

            class Client(
                @Url val timeout: Int,
                @Url val retry: Boolean,
                @Other val port: Long,
                @Other val ratio: Double,
                @Url val optional: Int?
            )

            class Screen {
                @Inject
                lateinit var client: Client

                @Inject
                @Url
                lateinit var lazy: Lazy<Int>
            }
            """
        )

        val screen = result.create("Screen")

        assertEquals(30, screen.read("client").read("timeout"))
        assertEquals(true, screen.read("client").read("retry"))
        assertEquals(80L, screen.read("client").read("port"))
        assertEquals(0.5, screen.read("client").read("ratio"))
        assertEquals(30, screen.read("client").read("optional"))
        assertEquals(30, screen.lazyValue("lazy"))
    }

    @Test
    fun `prefers a provider to the constructor of the class`() {
        val result = build(
            """
            class Client(val name: String = "constructor")

            @Dependency
            fun client() = Client("function")

            class Screen {
                @Inject
                lateinit var client: Client
            }
            """
        )

        assertEquals("function", result.create("Screen").read("client").read("name"))
    }

    @Test
    fun `gives one object of a singleton function and tries again after a failure`() {
        val result = build(
            """
            class Client

            @Dependency
            @Singleton
            fun client(): Client {
                if (Counter.calls++ == 0) error("offline")
                return Client()
            }

            class Screen {
                @Inject
                lateinit var first: Client

                @Inject
                lateinit var second: Client
            }
            """
        )

        val failure = assertThrows(InvocationTargetException::class.java) {
            result.create("Screen")
        }
        val screen = result.create("Screen")

        assertEquals("offline", failure.cause?.message)
        assertSame(screen.read("first"), screen.read("second"))
        assertSame(screen.read("first"), result.create("Screen").read("first"))
        assertEquals(2, result.calls())
    }

    @Test
    fun `names the singleton function that is entered again`() {
        val result = build(
            """
            class Player(val playlist: Playlist)

            class Playlist(player: Lazy<Player>) {
                init {
                    player.value
                }
            }

            @Dependency
            @Singleton
            fun player(playlist: Playlist) = Player(playlist)

            class Screen {
                @Inject
                lateinit var player: Player
            }
            """
        )

        val failure = assertThrows(InvocationTargetException::class.java) {
            result.create("Screen")
        }

        assertEquals(
            "test.player() is requested while it is being created. " +
                "Do not read its Lazy in a constructor or init block.",
            failure.cause?.message
        )
    }

    @Test
    fun `tells overloads apart`() {
        val result = build(
            """
            @Dependency
            @Url
            fun value() = "plain"

            @Dependency
            @Other
            fun value(@Url source: String) = "made of " + source

            class Screen {
                @Inject
                @Other
                lateinit var value: String
            }
            """
        )

        assertEquals("made of plain", result.create("Screen").read("value"))
    }

    @Test
    fun `reports two providers of one key`() {
        assertError(
            "Several implementations of @Url kotlin.String: test.first(), test.second. Requested by Screen.url. " +
                "Give all but one another qualifier.",
            """
            @Dependency
            @Url
            fun first() = "1"

            @Dependency
            @Url
            val second = "2"

            class Screen {
                @Inject
                @Url
                lateinit var url: String
            }
            """
        )
    }

    @Test
    fun `takes a provider over a class`() {
        build(
            """
            interface Repo

            class RepoImpl : Repo

            @Dependency
            fun repo(): Repo = RepoImpl()

            class Screen {
                @Inject
                lateinit var repo: Repo
            }
            """
        )

        assertEquals(listOf("Screen.repo -> repo() (test)"), report().lines())
    }

    @Test
    fun `takes a provider of a class over its subclass`() {
        build(
            """
            open class Base

            class Derived : Base()

            @Dependency
            fun base() = Base()

            class Screen {
                @Inject
                lateinit var base: Base
            }
            """
        )

        assertEquals(listOf("Screen.base -> base() (test)"), report().lines())
    }

    @Test
    fun `takes the provider of the only class for a supertype`() {
        build(
            """
            interface Repo

            class RepoImpl : Repo

            @Dependency
            fun repo() = RepoImpl()

            class Screen {
                @Inject
                lateinit var repo: Repo
            }
            """
        )

        assertEquals(listOf("Screen.repo -> repo() (test)"), report().lines())
    }

    @Test
    fun `reports a missing provider of a qualified value`() {
        assertError(
            "No implementation of @Url kotlin.String. Requested by Screen.client -> client.url. " +
                "Implementations with other qualifiers: @Other test.other.",
            """
            class Client

            @Dependency
            fun client(@Url url: String) = Client()

            @Dependency
            @Other
            val other = "other"

            class Screen {
                @Inject
                lateinit var client: Client
            }
            """
        )
    }

    @Test
    fun `finds a cycle through functions`() {
        assertError(
            "Dependency cycle: test.first() -> test.second() -> test.first(). " +
                "Requested by Screen.first -> first.second -> second.first. " +
                "Use Lazy<...> on one of these dependencies to break the cycle.",
            """
            class First
            class Second

            @Dependency
            fun first(second: Second) = First()

            @Dependency
            fun second(first: First) = Second()

            class Screen {
                @Inject
                lateinit var first: First
            }
            """
        )
    }

    @Test
    fun `finds a cycle through an injected field of a returned class`() {
        assertError(
            "Dependency cycle: test.Second -> test.first() -> test.Second. " +
                "Requested by First.second -> Second.first -> First.second. " +
                "Use Lazy<...> on one of these dependencies to break the cycle.",
            """
            class First {
                @Inject
                lateinit var second: Second
            }

            class Second(val first: First)

            @Dependency
            fun first() = First()

            class Screen {
                @Inject
                lateinit var first: First
            }
            """
        )
    }

    @Test
    fun `breaks a cycle of functions with Lazy`() {
        val result = build(
            """
            class Player(val playlist: Playlist)
            class Playlist(val player: Lazy<Player>)

            @Dependency
            @Singleton
            fun player(playlist: Playlist) = Player(playlist)

            @Dependency
            @Singleton
            fun playlist(player: Lazy<Player>) = Playlist(player)

            class Screen {
                @Inject
                lateinit var player: Player
            }
            """
        )

        val player = result.create("Screen").read("player")

        assertSame(player, player.read("playlist").lazyValue("player"))
    }

    @Test
    fun `reports providers it cannot call`() {
        val cases = listOf(
            "@Dependency\n@Url\nprivate fun url() = \"\"" to
                "@Dependency needs a public or internal declaration, test.url() is private.",
            "@Dependency\n@Url\nprivate val url = \"\"" to
                "@Dependency needs a public or internal declaration, test.url is private.",
            "@Dependency\n@Url\nsuspend fun url() = \"\"" to
                "@Dependency does not support the suspend function test.url().",
            "@Dependency\n@Url\nfun Int.url() = \"\"" to
                "@Dependency does not support the extension test.url().",
            "@Dependency\n@Url\nval Int.url get() = \"\"" to
                "@Dependency does not support the extension test.url.",
            "@Dependency\n@Url\nfun <T> url() = \"\"" to
                "@Dependency does not support the generic function test.url().",
            "object Config {\n    @Dependency\n    @Url\n    fun url() = \"\"\n}" to
                "@Dependency needs a top-level function or property, test.Config.url() is a member.",
            "class Config {\n    @Dependency\n    @Url\n    val url = \"\"\n}" to
                "@Dependency needs a top-level function or property, test.Config.url is a member.",
            "fun outer() {\n    @Dependency\n    @Url\n    fun url() = \"\"\n}" to
                "@Dependency needs a top-level function or property, url() is local.",
            "@Dependency\n@Url\nfun url(vararg parts: String) = \"\"" to
                "@Dependency does not support the vararg parameter parts of test.url().",
            "@Dependency\n@Url\nfun url(): String? = null" to
                "@Dependency needs a non-null return type, test.url() returns kotlin.String?.",
            "@Dependency\nfun url() {\n}" to
                "@Dependency needs a value to provide, test.url() returns kotlin.Unit.",
            "@Dependency\nfun url(): Nothing = error(\"\")" to
                "@Dependency needs a value to provide, test.url() returns kotlin.Nothing.",
            "@Dependency\nfun names() = listOf(\"\")" to
                "@Dependency does not support the type of test.names(): kotlin.collections.List<kotlin.String>.",
            "class Model : androidx.lifecycle.ViewModel()\n\n@Dependency\nfun model() = Model()" to
                "@Dependency cannot provide a ViewModel, test.model() returns test.Model. " +
                "The graph creates it for its screen.",
            "@Dependency\nfun state() = androidx.lifecycle.SavedStateHandle()" to
                "@Dependency cannot provide SavedStateHandle, test.state() returns it. " +
                "Take it in a ViewModel constructor.",
            "@Dependency\n@Url\nfun url() = lazy { \"\" }" to
                "@Dependency cannot provide Lazy<T>, test.url() returns it. " +
                "Return the value itself and request Lazy<T>.",
            "@Dependency\nfun url() = \"\"" to
                "@Dependency test.url() returns kotlin.String, it needs a qualifier.",
            "@Dependency\nval timeout = 30" to
                "@Dependency test.timeout returns kotlin.Int, it needs a qualifier.",
            "@Url\nfun url() = \"\"" to
                "test.url() has the qualifier @Url, a qualifier needs @Dependency.",
            "@Url\nval url = \"\"" to
                "test.url has the qualifier @Url, a qualifier needs @Dependency.",
            "@Singleton\nfun url() = \"\"" to
                "test.url() has @Singleton, it needs @Dependency.",
            "@Dependency\n@Url\n@Other\nfun url() = \"\"" to
                "Several qualifiers on test.url(): @Other, @Url.",
            "class Client\n\n@Dependency\nfun client(@Url @Other url: String) = Client()\n\n" +
                "class Screen {\n    @Inject\n    lateinit var client: Client\n}\n\n" +
                "@Dependency\n@Url\nval url = \"\"" to
                "Several qualifiers on client.url: @Other, @Url."
        )

        val actual = cases.map { (code, _) ->
            val result = compile(URLS.trimIndent() + "\n" + code, folder.newFolder())
            return@map code to errors(result)
        }

        assertEquals(cases.map { (code, error) -> code to listOf("e: $error") }, actual)
    }

    @Test
    fun `writes providers into the report and the readable graph`() {
        val result = build(
            """
            class Client(val url: String)

            @Dependency
            @Url
            val baseUrl = "url"

            @Dependency
            @Singleton
            fun client(@Url url: String) = Client(url)

            @Dependency
            @Other
            fun client2(client: Client) = Client(client.url)

            @Dependency
            @Other
            fun helper(value: Int) = ""

            class Screen {
                @Inject
                lateinit var client: Client

                @Inject
                @Other
                lateinit var other: Client
            }
            """
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        assertEquals("4 injections, 3 objects", File(folder.root, "summary.txt").readText())
        assertEquals(
            """
            Screen.client -> client() (test)
            Screen.other -> @Other client2() (test)
            client.url -> @Url baseUrl (test)
            client2.client -> client() (test)
            unused: @Other helper(kotlin.Int) (test)
            """.trimIndent(),
            report()
        )
        assertEquals(
            """
            // client.url
            fun baseUrl(): String = test.baseUrl

            // Screen.client, client2.client
            // singleton
            val client: Client by lazy { test.client(url = baseUrl()) }

            // Screen.other
            fun client2(): Client = test.client2(client = client)
            """.trimIndent() + "\n",
            File(folder.root, "Graph.kt").readText()
        )
    }

    @Test
    fun `calls providers of a library module`() {
        val library = compile(
            URLS.trimIndent() + "\n" + """
            class Client(val url: String, val timeout: Int)

            @Dependency
            @Url
            internal val url = "library"

            @Dependency
            @Url
            const val TIMEOUT = 5

            @Dependency
            @Singleton
            fun client(@Url url: String, @Url timeout: Int) = Client(url, timeout)
            """.trimIndent(),
            folder.newFolder("library"),
            graph = false
        )
        val app = compile(
            """
            class Screen {
                @Inject
                lateinit var client: Client
            }
            """,
            folder.newFolder("app"),
            library = library,
            name = "App.kt"
        )

        assertEquals(app.messages, KotlinCompilation.ExitCode.OK, app.exitCode)
        val client = load(app, library, "test.Screen").read("client")
        assertEquals("library", client.read("url"))
        assertEquals(5, client.read("timeout"))
    }

    @Test
    fun `replaces a provider with a fake class or function`() {
        val library = compile(
            URLS.trimIndent() + "\n" + """
            interface Repo {
                fun name(): String
            }

            class RealRepo : Repo {
                override fun name() = "real"
            }

            @Dependency
            fun repo(): Repo = RealRepo()

            @Dependency
            @Url
            fun url() = "real"
            """.trimIndent(),
            folder.newFolder("library"),
            graph = false
        )
        val app = compile(
            """
            class FakeRepo : Repo {
                override fun name() = "fake"
            }

            @Dependency
            @Url
            fun url() = "fake"

            class Screen {
                @Inject
                lateinit var repo: Repo

                @Inject
                @Url
                lateinit var url: String
            }
            """,
            folder.newFolder("app"),
            true,
            library,
            name = "App.kt"
        )

        assertEquals(app.messages, KotlinCompilation.ExitCode.OK, app.exitCode)
        val screen = load(app, library, "test.Screen")
        assertEquals("fake", screen.read("url"))
        assertEquals("test.FakeRepo", screen.read("repo").javaClass.name)
        assertEquals(
            """
            Screen.repo -> FakeRepo (test), replaces repo()
            Screen.url -> @Url url() (test), replaces url()
            unused: @Url url() (test)
            unused: repo() (test)
            """.trimIndent(),
            File(folder.root, "app/report.txt").readText()
        )
    }

    @Test
    fun `replaces a dependency class with a fake function`() {
        val library = compile(
            """
            interface Repo

            class RealRepo : Repo
            """,
            folder.newFolder("library"),
            graph = false
        )
        val app = compile(
            """
            class FakeRepo : Repo

            @Dependency
            fun fakeRepo(): Repo = FakeRepo()

            class Screen {
                @Inject
                lateinit var repo: Repo
            }
            """,
            folder.newFolder("app"),
            true,
            library,
            name = "App.kt"
        )

        assertEquals(app.messages, KotlinCompilation.ExitCode.OK, app.exitCode)
        assertEquals("test.FakeRepo", load(app, library, "test.Screen").read("repo").javaClass.name)
    }

    private fun library(code: String, name: String = "Test.kt"): JvmCompilationResult {
        val result = compile(
            URLS.trimIndent() + "\n" + code.trimIndent(),
            folder.newFolder("library"),
            graph = false,
            name = name
        )
        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        return result
    }

    private fun testApp(library: JvmCompilationResult, code: String, name: String): JvmCompilationResult {
        return compile(code, folder.newFolder("app"), true, library, name = name)
    }

    @Test
    fun `refuses a test file that hides the file of a used provider`() {
        val library = library(
            """
            @Dependency
            @Url
            fun u() = "real"
            """
        )
        val app = testApp(
            library,
            """
            @Dependency
            @Other
            fun u() = "fake"

            class Screen {
                @Inject
                @Url
                lateinit var url: String
            }
            """,
            "Test.kt"
        )

        assertEquals(app.messages, KotlinCompilation.ExitCode.COMPILATION_ERROR, app.exitCode)
        assertEquals(
            app.messages,
            listOf(
                "e: The test file Test.kt hides the file of test.u(), both are the class test.TestKt. " +
                    "Rename the test file."
            ),
            errors(app)
        )
    }

    @Test
    fun `refuses a test file with only a type alias that hides a main file`() {
        val library = library(
            """
            @Dependency
            @Url
            fun u() = "real"
            """
        )
        val app = testApp(
            library,
            """
            typealias Id = String

            class Screen {
                @Inject
                @Url
                lateinit var url: String
            }
            """,
            "Test.kt"
        )

        assertEquals(
            app.messages,
            listOf(
                "e: The test file Test.kt hides the file of test.u(), both are the class test.TestKt. " +
                    "Rename the test file."
            ),
            errors(app)
        )
    }

    @Test
    fun `asks to change the JvmName of a test file that hides a main file`() {
        val library = library(
            """
            @Dependency
            @Url
            fun u() = "real"
            """
        )
        val app = compile(
            """
            fun helper() = 1

            class Screen {
                @Inject
                @Url
                lateinit var url: String
            }
            """,
            folder.newFolder("app"),
            true,
            library,
            name = "Helper.kt",
            header = "@file:JvmName(\"TestKt\")\n\npackage test"
        )

        assertEquals(
            app.messages,
            listOf(
                "e: The test file Helper.kt hides the file of test.u(), both are the class test.TestKt. " +
                    "Change its @file:JvmName."
            ),
            errors(app)
        )
    }

    @Test
    fun `names every used provider of a hidden file`() {
        val library = library(
            """
            @Dependency
            @Url
            fun url() = "real"

            @Dependency
            @Other
            val other = "real"
            """
        )
        val app = testApp(
            library,
            """
            @Dependency
            @Url
            fun url() = "fake"

            class Screen {
                @Inject
                @Url
                lateinit var url: String

                @Inject
                @Other
                lateinit var other: String
            }
            """,
            "Test.kt"
        )

        assertEquals(
            app.messages,
            listOf(
                "e: The test file Test.kt hides the file of test.other, both are the class test.TestKt. " +
                    "Rename the test file."
            ),
            errors(app)
        )
    }

    @Test
    fun `lets a test file keep a main name when no provider of it is used`() {
        val library = library(
            """
            @Dependency
            @Url
            fun url() = "real"
            """
        )
        val app = testApp(
            library,
            """
            @Dependency
            @Url
            fun url() = "fake"

            class Screen {
                @Inject
                @Url
                lateinit var url: String
            }
            """,
            "Test.kt"
        )

        assertEquals(app.messages, KotlinCompilation.ExitCode.OK, app.exitCode)
        assertEquals("fake", load(app, library, "test.Screen").read("url"))
    }

    @Test
    fun `lets a test file of classes keep a main name`() {
        val library = library(
            """
            @Dependency
            @Url
            fun url() = "real"
            """
        )
        val app = testApp(
            library,
            """
            class Screen {
                @Inject
                @Url
                lateinit var url: String
            }
            """,
            "Test.kt"
        )

        assertEquals(app.messages, KotlinCompilation.ExitCode.OK, app.exitCode)
        assertEquals("real", load(app, library, "test.Screen").read("url"))
    }

    @Test
    fun `reports a qualified Lazy without a provider as a missing implementation`() {
        assertError(
            "No implementation of @Url kotlin.String. Requested by Screen.url. " +
                "Add a @Dependency @Url function or property that returns it.",
            """
            class Screen {
                @Inject
                @Url
                lateinit var url: Lazy<String>
            }
            """
        )
    }

    @Test
    fun `fails a qualified Lazy without a provider only on access in a test`() {
        val result = build(
            """
            class Screen {
                @Inject
                @Url
                lateinit var url: Lazy<Int>
            }
            """,
            true
        )
        val screen = result.create("Screen")

        val failure = assertThrows(IllegalStateException::class.java) {
            screen.lazyValue("url")
        }

        assertEquals(
            "No implementation of @Url kotlin.Int. Add a @Dependency @Url function or property that returns it.",
            failure.message
        )
    }

    @Test
    fun `does not take a subclass for a Lazy of a concrete platform class`() {
        assertError(
            "kotlin.Lazy<java.lang.Thread> is not supported, Lazy<T> needs a class that the graph creates. " +
                "Requested by Screen.thread.",
            """
            class Worker : Thread()

            class Screen {
                @Inject
                lateinit var thread: Lazy<Thread>
            }
            """
        )
    }

    @Test
    fun `asks for a provider of a final platform class`() {
        assertError(
            "No implementation of @Url java.util.UUID. Requested by Screen.id. " +
                "Add a @Dependency @Url function or property that returns it.",
            """
            class Screen {
                @Inject
                @Url
                lateinit var id: java.util.UUID
            }
            """
        )
    }

    @Test
    fun `asks to put Singleton on the function that returns a singleton class`() {
        assertError(
            "@Dependency test.client() returns the @Singleton class test.Client, put @Singleton on the function.",
            """
            @Singleton
            class Client

            @Dependency
            fun client() = Client()
            """
        )
    }

    @Test
    fun `asks for a singleton function instead of a getter that returns a singleton class`() {
        assertError(
            "@Dependency test.client returns the @Singleton class test.Client from a getter, " +
                "use a @Singleton function instead.",
            """
            @Singleton
            class Client

            @Dependency
            val client: Client
                get() = Client()
            """
        )
    }

    @Test
    fun `accepts a stored property of a singleton class`() {
        val result = build(
            """
            @Singleton
            class Client

            @Dependency
            val client = Client()

            class Screen {
                @Inject
                lateinit var first: Client

                @Inject
                lateinit var second: Client
            }
            """
        )

        val screen = result.create("Screen")

        assertSame(screen.read("first"), screen.read("second"))
    }

    @Test
    fun `accepts a singleton function of a singleton class`() {
        val result = build(
            """
            @Singleton
            class Client

            @Dependency
            @Singleton
            fun client() = Client()

            class Screen {
                @Inject
                lateinit var first: Client

                @Inject
                lateinit var second: Client
            }
            """
        )

        val screen = result.create("Screen")

        assertSame(screen.read("first"), screen.read("second"))
    }

    @Test
    fun `refuses annotations it would ignore on member and local functions`() {
        val cases = listOf(
            "class Config {\n    @Singleton\n    fun url() = \"\"\n}" to
                "test.Config.url() has @Singleton, only a class or a top-level @Dependency function can have it.",
            "fun outer() {\n    @Singleton\n    fun url() = \"\"\n}" to
                "url() has @Singleton, only a class or a top-level @Dependency function can have it.",
            "class Config {\n    @Url\n    fun url() = \"\"\n}" to
                "test.Config.url() has the qualifier @Url, a function can have it only as a top-level @Dependency.",
            "fun outer() {\n    @Url\n    fun url() = \"\"\n}" to
                "url() has the qualifier @Url, a function can have it only as a top-level @Dependency."
        )

        val actual = cases.map { (code, _) ->
            val result = compile(URLS.trimIndent() + "\n" + code, folder.newFolder())
            return@map code to errors(result)
        }

        assertEquals(cases.map { (code, error) -> code to listOf("e: $error") }, actual)
    }

    @Test
    fun `stops after the errors of providers`() {
        val request = "\n\nclass Screen {\n    @Inject\n    @Url\n    lateinit var url: String\n}"
        val cases = listOf(
            "@Dependency\n@Url\nprivate val url = \"\"" to
                "@Dependency needs a public or internal declaration, test.url is private.",
            "object Config {\n    @Dependency\n    @Url\n    fun url() = \"\"\n}" to
                "@Dependency needs a top-level function or property, test.Config.url() is a member.",
            "@Url\nfun url() = \"\"" to
                "test.url() has the qualifier @Url, a qualifier needs @Dependency."
        )

        val actual = cases.map { (code, _) ->
            val result = compile(URLS.trimIndent() + "\n" + code + request, folder.newFolder())
            return@map code to errors(result)
        }

        assertEquals(cases.map { (code, error) -> code to listOf("e: $error") }, actual)
    }

    @Test
    fun `tells apart providers with equal names by their file`() {
        val library = library(
            """
            class Client

            @Dependency
            fun client() = Client()
            """,
            "First.kt"
        )
        val app = compile(
            """
            @Dependency
            fun client() = Client()

            class Screen {
                @Inject
                lateinit var client: Client
            }
            """,
            folder.newFolder("app"),
            library = library,
            name = "Second.kt"
        )

        assertEquals(
            app.messages,
            listOf(
                "e: Several implementations of test.Client: test.client() in FirstKt, " +
                    "test.client() in SecondKt. Requested by Screen.client. Give all but one a qualifier."
            ),
            errors(app)
        )
    }

    @Test
    fun `does not let a provider of the unnamed package read as recursion`() {
        val result = compile(
            """
            class Client

            @Dependency
            fun client() = Client()

            class Screen {
                @Inject
                lateinit var client: Client
            }
            """,
            folder.root,
            header = ""
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        assertEquals("// Screen.client\nfun client2(): Client = client()\n", File(folder.root, "Graph.kt").readText())
    }

    @Test
    fun `keeps the backticks of a provider in the readable graph`() {
        val result = build(
            """
            class Client(val url: String)

            @Dependency
            @Url
            val `base url` = "url"

            @Dependency
            fun `make client`(@Url `the url`: String) = Client(`the url`)

            class Screen {
                @Inject
                lateinit var client: Client
            }
            """
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        assertEquals(
            """
            // make client.the url
            fun baseUrl(): String = test.`base url`

            // Screen.client
            fun makeClient(): Client = test.`make client`(`the url` = baseUrl())
            """.trimIndent() + "\n",
            File(folder.root, "Graph.kt").readText()
        )
    }

    @Test
    fun `names a context parameter`() {
        assertError(
            "@Dependency does not support the context parameter of test.url().",
            """
            class Scope

            @Dependency
            @Url
            context(scope: Scope)
            fun url() = ""
            """
        )
    }

    private fun load(app: JvmCompilationResult, library: JvmCompilationResult, name: String): Any {
        val classes = listOf(app, library).map { it.outputDirectory.toURI().toURL() }
        val loader = URLClassLoader(classes.toTypedArray(), javaClass.classLoader)
        return loader.loadClass(name).getDeclaredConstructor().newInstance()
    }
}
