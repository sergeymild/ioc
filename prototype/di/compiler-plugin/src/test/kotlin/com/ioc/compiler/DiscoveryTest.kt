@file:OptIn(ExperimentalCompilerApi::class)

package com.ioc.compiler

import com.tschuchort.compiletesting.JvmCompilationResult
import com.tschuchort.compiletesting.KotlinCompilation
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

private const val REQUEST = """
class Screen {
    @Inject
    lateinit var player: Player
}
"""

class DiscoveryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun build(code: String): JvmCompilationResult {
        return compile(code + REQUEST, folder.root)
    }

    private fun main(code: String): JvmCompilationResult {
        return compile(code, folder.newFolder("main"), graph = false, header = "package library")
    }

    private fun fixtures(main: JvmCompilationResult, code: String): JvmCompilationResult {
        return compile(
            code,
            folder.newFolder("fixtures"),
            test = true,
            library = main,
            graph = false,
            name = "Fixtures.kt",
            header = "package library"
        )
    }

    private fun unmarked(code: String, packages: Map<String, String> = emptyMap()): JvmCompilationResult {
        return compile(
            code,
            folder.newFolder("unmarked"),
            graph = false,
            packages = packages,
            header = "package library",
            plugin = false
        )
    }

    private fun assertCreatedByAndroid(result: JvmCompilationResult) {
        assertErrors(
            result,
            "No implementation of test.Player. Requested by Screen.player. test.Impl is created by Android. " +
                "Return an implementation from a @Dependency property or function of type test.Player."
        )
    }

    private fun assertSkipped(result: JvmCompilationResult, reason: String) {
        assertErrors(
            result,
            "No implementation of test.Player. Requested by Screen.player. $reason. " +
                "Change it or return an implementation from a @Dependency property or function of type test.Player."
        )
    }

    private fun assertBuilds(result: JvmCompilationResult, expected: String) {
        val screen = result.create("Screen")

        assertEquals(expected, screen.read("player").javaClass.name)
    }

    private fun assertErrors(result: JvmCompilationResult, expected: String) {
        assertEquals(result.messages, KotlinCompilation.ExitCode.COMPILATION_ERROR, result.exitCode)
        assertEquals(
            result.messages,
            listOf("e: $expected"),
            result.messages.lines().filter { it.startsWith("e: ") }
        )
    }

    @Test
    fun `takes the only implementation through an abstract class`() {
        val result = build(
            """
            interface Player

            abstract class BasePlayer : Player

            class VideoPlayer : BasePlayer()
            """
        )

        assertBuilds(result, "test.VideoPlayer")
    }

    @Test
    fun `keeps one instance of a singleton`() {
        val result = build(
            """
            interface Player

            @Singleton
            class VideoPlayer : Player
            """
        )

        assertSame(result.create("Screen").read("player"), result.create("Screen").read("player"))
    }

    @Test
    fun `skips a class nested in a private class`() {
        val result = build(
            """
            interface Player

            class VideoPlayer : Player

            private class Outer {
                class Nested : Player
            }
            """
        )

        assertBuilds(result, "test.VideoPlayer")
    }

    @Test
    fun `takes a plain class with a qualifier for its qualifier`() {
        val result = compile(
            """
            interface Player

            class AudioPlayer : Player

            @Qualifier
            annotation class Video

            @Video
            class VideoPlayer : Player

            class Screen {
                @Inject
                @Video
                lateinit var player: Player
            }
            """,
            folder.root
        )

        assertBuilds(result, "test.VideoPlayer")
    }

    @Test
    fun `counts a decorator as an implementation`() {
        val result = build(
            """
            interface Player

            class VideoPlayer : Player

            class LoggingPlayer(val player: Player) : Player
            """
        )

        assertErrors(
            result,
            "Several implementations of test.Player: test.LoggingPlayer, test.VideoPlayer. " +
                "Requested by Screen.player. Give all but one a qualifier."
        )
    }

    @Test
    fun `gives a decorator the implementation with a qualifier`() {
        val result = build(
            """
            interface Player

            @Qualifier
            annotation class Plain

            @Plain
            class VideoPlayer : Player

            class LoggingPlayer(@Plain val player: Player) : Player
            """
        )

        assertBuilds(result, "test.LoggingPlayer")
    }

    @Test
    fun `asks for another qualifier for two implementations with one qualifier`() {
        val result = compile(
            """
            interface Player

            @Qualifier
            annotation class Video

            @Video
            class FirstPlayer : Player

            @Video
            class SecondPlayer : Player

            class Screen {
                @Inject
                @Video
                lateinit var player: Player
            }
            """,
            folder.root
        )

        assertErrors(
            result,
            "Several implementations of @Video test.Player: test.FirstPlayer, test.SecondPlayer. " +
                "Requested by Screen.player. Give all but one another qualifier."
        )
    }

    @Test
    fun `does not take an object`() {
        val result = build(
            """
            interface Player

            object SilentPlayer : Player

            class VideoPlayer : Player
            """
        )

        assertBuilds(result, "test.VideoPlayer")
    }

    @Test
    fun `names the object that is the only implementation`() {
        val result = build(
            """
            interface Player

            object VideoPlayer : Player
            """
        )

        assertErrors(
            result,
            "No implementation of test.Player. Requested by Screen.player. test.VideoPlayer is an object. " +
                "Make it a class or return it from a @Dependency property or function of type test.Player."
        )
    }

    @Test
    fun `rejects an object in tests that implements a requested type`() {
        val library = main(
            """
            interface Player

            class VideoPlayer : Player
            """
        )

        val result = compile(
            "import library.Player\n\nobject FakePlayer : Player\n$REQUEST",
            folder.newFolder("test"),
            test = true,
            library = library
        )

        assertErrors(
            result,
            "test.FakePlayer is an object, it is not taken as an implementation of library.Player. " +
                "Requested by Screen.player. " +
                "Make it a class or return it from a @Dependency property or function of type library.Player."
        )
    }

    @Test
    fun `takes an object in tests from a property`() {
        val library = main(
            """
            interface Player

            class VideoPlayer : Player
            """
        )

        val result = compile(
            """
            import library.Player

            object FakePlayer : Player

            @Dependency
            val player: Player = FakePlayer

            class Screen {
                @Inject
                lateinit var player: Player
            }
            """,
            folder.newFolder("test"),
            test = true,
            library = library
        )

        assertBuilds(result, "test.FakePlayer")
    }

    @Test
    fun `keeps a main provider over a main class in tests`() {
        val library = main(
            """
            interface Player

            class AudioPlayer : Player

            class VideoPlayer : Player

            @Dependency
            fun player(): Player = VideoPlayer()
            """
        )

        val result = compile(
            "import library.Player\n$REQUEST",
            folder.newFolder("test"),
            test = true,
            library = library
        )

        assertBuilds(result, "library.VideoPlayer")
    }

    @Test
    fun `does not search a module without the plugin`() {
        val library = compile(
            """
            interface Player

            class VideoPlayer : Player
            """,
            folder.newFolder("library"),
            graph = false,
            header = "package library",
            plugin = false
        )

        val result = compile(
            "import library.Player\n$REQUEST",
            folder.newFolder("app"),
            library = library
        )

        assertErrors(
            result,
            "No implementation of library.Player. Requested by Screen.player. " +
                "Add a class that implements it in a module with the com.ioc.di plugin."
        )
    }

    @Test
    fun `finds a class that implements a mapped platform interface in another module`() {
        val library = main(
            """
            @Qualifier("short")
            class Text : CharSequence {
                override val length = 0

                override fun get(index: Int): Char {
                    return ' '
                }

                override fun subSequence(startIndex: Int, endIndex: Int): CharSequence {
                    return this
                }
            }
            """
        )

        val result = compile(
            """
            class Screen {
                @Inject
                @Qualifier("short")
                lateinit var player: CharSequence
            }
            """,
            folder.newFolder("app"),
            library = library
        )

        assertBuilds(result, "library.Text")
    }

    @Test
    fun `follows a hierarchy through a library without the plugin`() {
        val library = unmarked("interface Player\n\nabstract class BasePlayer : Player")

        val result = compile(
            "import library.*\n\nclass MyPlayer : BasePlayer()\n$REQUEST",
            folder.newFolder("app"),
            library = library
        )

        assertBuilds(result, "test.MyPlayer")
    }

    @Test
    fun `counts an implementation behind a library without the plugin`() {
        val library = unmarked("interface Player\n\nabstract class BasePlayer : Player")

        val result = compile(
            "import library.*\n\nclass MyPlayer : BasePlayer()\n\nclass Other : Player\n$REQUEST",
            folder.newFolder("app"),
            library = library
        )

        assertErrors(
            result,
            "Several implementations of library.Player: test.MyPlayer, test.Other. " +
                "Requested by Screen.player. Give all but one a qualifier."
        )
    }

    @Test
    fun `does not take a class of a library without the plugin`() {
        val library = unmarked("interface Player\n\nopen class BasePlayer : Player")

        val result = compile(
            "import library.*\n\nclass MyPlayer : BasePlayer()\n$REQUEST",
            folder.newFolder("app"),
            library = library
        )

        assertBuilds(result, "test.MyPlayer")
    }

    @Test
    fun `follows a hierarchy through the JDK`() {
        val result = compile(
            """
            class Job : Thread()

            class Screen {
                @Inject
                lateinit var player: Runnable
            }
            """,
            folder.root
        )

        assertBuilds(result, "test.Job")
    }

    @Test
    fun `lists a test class next to its open superclass in tests`() {
        val result = compile(
            """
            open class Player

            class SlowPlayer : Player()
            """ + REQUEST,
            folder.root,
            test = true
        )

        assertErrors(
            result,
            "Several implementations of test.Player: test.Player, test.SlowPlayer. " +
                "Requested by Screen.player. These classes of the test sources compete to be the fake. " +
                "Make the helpers private or anonymous, or give all but one a qualifier."
        )
    }

    @Test
    fun `finds classes with a dollar in the name in another module`() {
        val library = main(
            """
            interface Player

            interface Codec

            class `Video${'$'}Player` : Player

            class `Outer${'$'}Name` {
                class Nested : Codec
            }
            """
        )

        val result = compile(
            """
            import library.Codec
            import library.Player

            class Screen {
                @Inject
                lateinit var player: Player

                @Inject
                lateinit var codec: Codec
            }
            """,
            folder.newFolder("app"),
            library = library
        )

        val screen = result.create("Screen")
        assertEquals("library.Video\$Player", screen.read("player").javaClass.name)
        assertEquals("library.Outer\$Name\$Nested", screen.read("codec").javaClass.name)
    }

    @Test
    fun `replaces a main class with a fake of another test code module`() {
        val main = main("interface Player\n\nclass VideoPlayer : Player")
        val fixtures = compile(
            "import library.Player\n\nclass FakePlayer : Player",
            folder.newFolder("fixtures"),
            test = true,
            library = main,
            graph = false,
            header = "package fixtures"
        )

        val result = compile(
            "import library.Player\n$REQUEST",
            folder.newFolder("test"),
            test = true,
            library = main,
            libraries = listOf(fixtures)
        )

        assertBuilds(result, "fixtures.FakePlayer")
    }

    @Test
    fun `lists a fake of another test code module and an own fake`() {
        val main = main("interface Player")
        val fixtures = compile(
            "import library.Player\n\nclass SharedPlayer : Player",
            folder.newFolder("fixtures"),
            test = true,
            library = main,
            graph = false,
            header = "package fixtures"
        )

        val result = compile(
            "import library.Player\n\nclass OwnPlayer : Player\n$REQUEST",
            folder.newFolder("test"),
            test = true,
            library = main,
            libraries = listOf(fixtures)
        )

        assertErrors(
            result,
            "Several implementations of library.Player: fixtures.SharedPlayer, test.OwnPlayer. " +
                "Requested by Screen.player. These classes of the test sources compete to be the fake. " +
                "Make the helpers private or anonymous, or give all but one a qualifier."
        )
    }

    @Test
    fun `replaces a main provider with a provider of another test code module`() {
        val main = main(
            """
            interface Player

            class VideoPlayer : Player

            @Dependency
            fun player(): Player = VideoPlayer()
            """
        )
        val fixtures = fixtures(
            main,
            "private class SharedPlayer : Player\n\n@Dependency\nfun player(): Player = SharedPlayer()"
        )

        val result = compile(
            "import library.Player\n$REQUEST",
            folder.newFolder("test"),
            test = true,
            library = main,
            libraries = listOf(fixtures)
        )

        assertBuilds(result, "library.SharedPlayer")
    }

    @Test
    fun `replaces a main class with a provider of another test code module`() {
        val main = main("interface Player\n\nclass VideoPlayer : Player")
        val fixtures = fixtures(main, "@Dependency\nfun shared(): Player = object : Player {}")
        val directory = folder.newFolder("test")

        val result = compile(
            "import library.Player\n$REQUEST",
            directory,
            test = true,
            library = main,
            libraries = listOf(fixtures)
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        assertEquals(
            "Screen.player -> shared() (library), replaces VideoPlayer",
            File(directory, "report.txt").readText()
        )
    }

    @Test
    fun `lists a provider of another test code module and an own provider`() {
        val main = main("interface Player")
        val fixtures = fixtures(main, "@Dependency\nfun shared(): Player = object : Player {}")

        val result = compile(
            "import library.Player\n\n@Dependency\nfun own(): Player = object : Player {}\n$REQUEST",
            folder.newFolder("test"),
            test = true,
            library = main,
            libraries = listOf(fixtures)
        )

        assertErrors(
            result,
            "Several implementations of library.Player: library.shared(), test.own(). " +
                "Requested by Screen.player. Give all but one a qualifier."
        )
    }

    @Test
    fun `builds a class requested by its type inside a private class`() {
        val result = compile(
            """
            private class Outer {
                class Player

                class Screen {
                    @Inject
                    lateinit var player: Player
                }
            }
            """,
            folder.root
        )

        assertEquals("test.Outer${'$'}Player", result.create("Outer\$Screen").read("player").javaClass.name)
    }

    @Test
    fun `says why a requested class cannot be built`() {
        val result = build(
            """
            interface Player

            class Impl private constructor()

            class Holder {
                @Inject
                lateinit var impl: Impl
            }

            class Real : Player
            """
        )

        assertErrors(
            result,
            "Cannot build test.Impl, it has no public or internal primary constructor. Requested by Holder.impl."
        )
    }

    @Test
    fun `lists other qualifiers before a skipped class`() {
        val result = build(
            """
            interface Player

            @Qualifier("remote")
            class RemotePlayer : Player

            class CachedPlayer<T> : Player
            """
        )

        assertErrors(
            result,
            "No implementation of test.Player. Requested by Screen.player. " +
                "Implementations with other qualifiers: @Qualifier(\"remote\") test.RemotePlayer."
        )
    }

    @Test
    fun `names a visible skipped class before a private one`() {
        val result = build(
            """
            interface Player

            private class APlayer : Player

            class BPlayer<T> : Player
            """
        )

        assertSkipped(result, "test.BPlayer is generic")
    }

    @Test
    fun `does not take an annotation class`() {
        val result = compile(
            """
            annotation class Marker

            class Screen {
                @Inject
                lateinit var marker: Annotation
            }
            """,
            folder.root
        )

        assertErrors(
            result,
            "No implementation of kotlin.Annotation. Requested by Screen.marker. " +
                "Add a class that implements it in a module with the com.ioc.di plugin."
        )
    }

    @Test
    fun `rejects a class of the tests that cannot be built`() {
        val classes = mapOf(
            "class SilentPlayer<T> : Player" to "is generic",
            "class SilentPlayer private constructor() : Player" to "has no public or internal primary constructor",
            "class SilentPlayer : Player {\n    constructor(port: Int)\n}" to
                "has no public or internal primary constructor",
            "enum class SilentPlayer : Player { ONE }" to "is an enum",
            "@JvmInline\nvalue class SilentPlayer(val port: Int) : Player" to "is a value class"
        )
        val library = main("interface Player\n\nclass VideoPlayer : Player")
        for ((code, reason) in classes) {
            val result = compile(
                "import library.Player\n\n$code\n$REQUEST",
                folder.newFolder(),
                test = true,
                library = library
            )

            assertErrors(
                result,
                "test.SilentPlayer $reason, it is not taken as an implementation of library.Player. " +
                    "Requested by Screen.player. Change it or return an implementation from a @Dependency " +
                    "property or function of type library.Player."
            )
        }
    }

    @Test
    fun `rejects an inner class of the tests`() {
        val library = main("interface Player\n\nclass VideoPlayer : Player")

        val result = compile(
            "import library.Player\n\nclass Outer {\n    inner class SilentPlayer : Player\n}\n$REQUEST",
            folder.newFolder("test"),
            test = true,
            library = library
        )

        assertErrors(
            result,
            "test.Outer.SilentPlayer is an inner class, it is not taken as an implementation of library.Player. " +
                "Requested by Screen.player. Change it or return an implementation from a @Dependency " +
                "property or function of type library.Player."
        )
    }

    @Test
    fun `takes a provider of the tests over a class of the tests that cannot be built`() {
        val library = main("interface Player\n\nclass VideoPlayer : Player")

        val result = compile(
            """
            import library.Player

            class SilentPlayer<T> : Player

            @Dependency
            fun silent(): Player = SilentPlayer<Int>()
            """ + REQUEST,
            folder.newFolder("test"),
            test = true,
            library = library
        )

        assertBuilds(result, "test.SilentPlayer")
    }

    @Test
    fun `leaves out what the tests cannot build privately or Android creates`() {
        val android = unmarked("", mapOf("android.content" to "abstract class BroadcastReceiver"))
        val library = main("interface Player\n\nclass VideoPlayer : Player")

        val result = compile(
            """
            import library.Player

            private class SilentPlayer<T> : Player

            class Receiver : android.content.BroadcastReceiver(), Player
            """ + REQUEST,
            folder.newFolder("test"),
            test = true,
            library = library,
            libraries = listOf(android)
        )

        assertBuilds(result, "library.VideoPlayer")
    }

    @Test
    fun `reports what a fake provider replaces`() {
        val library = main("interface Player\n\nclass VideoPlayer : Player")
        val directory = folder.newFolder("test")

        val result = compile(
            """
            import library.Player

            @Dependency
            fun fake(): Player = object : Player {}
            """ + REQUEST,
            directory,
            test = true,
            library = library
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        assertEquals(
            "Screen.player -> fake() (test), replaces VideoPlayer",
            File(directory, "report.txt").readText()
        )
    }

    @Test
    fun `finds a subclass with the requested qualifier of an open class`() {
        val result = compile(
            """
            open class Player

            @Qualifier("fast")
            class FastPlayer : Player()

            class Screen {
                @Inject
                @Qualifier("fast")
                lateinit var player: Player
            }
            """,
            folder.root
        )

        assertBuilds(result, "test.FastPlayer")
    }

    @Test
    fun `builds an open class itself without a qualifier`() {
        val result = build(
            """
            open class Player

            class SlowPlayer : Player()
            """
        )

        assertBuilds(result, "test.Player")
    }

    @Test
    fun `names a class with a private constructor`() {
        val result = build(
            """
            interface Player

            class Impl private constructor() : Player
            """
        )

        assertSkipped(result, "test.Impl has no public or internal primary constructor")
    }

    @Test
    fun `names a class with only a secondary constructor`() {
        val result = build(
            """
            interface Player

            class Impl : Player {
                constructor(port: Int)
            }
            """
        )

        assertSkipped(result, "test.Impl has no public or internal primary constructor")
    }

    @Test
    fun `names a generic class`() {
        val result = build(
            """
            interface Player

            class Impl<T> : Player
            """
        )

        assertSkipped(result, "test.Impl is generic")
    }

    @Test
    fun `names an enum`() {
        val result = build(
            """
            interface Player

            enum class Impl : Player {
                ONE
            }
            """
        )

        assertSkipped(result, "test.Impl is an enum")
    }

    @Test
    fun `names an inner class`() {
        val result = build(
            """
            interface Player

            class Outer {
                inner class Impl : Player
            }
            """
        )

        assertSkipped(result, "test.Outer.Impl is an inner class")
    }

    @Test
    fun `names a private class`() {
        val result = build(
            """
            interface Player

            private class Impl : Player
            """
        )

        assertSkipped(result, "test.Impl is not public or internal")
    }

    @Test
    fun `leaves the private objects of the tests out`() {
        val library = main("interface Player\n\nclass VideoPlayer : Player")

        val result = compile(
            """
            import library.Player

            private object SilentPlayer : Player

            private class Holder {
                object HeldPlayer : Player
            }
            """ + REQUEST,
            folder.newFolder("test"),
            test = true,
            library = library
        )

        assertBuilds(result, "library.VideoPlayer")
    }

    @Test
    fun `does not take what Android creates`() {
        val classes = mapOf(
            "android.content" to "open class Context\n\n" +
                "abstract class BroadcastReceiver\n\n" +
                "abstract class ContentProvider",
            "android.view" to "open class View",
            "androidx.fragment.app" to "open class Fragment"
        )
        val supertypes = listOf(
            "android.content.Context",
            "android.content.BroadcastReceiver",
            "android.content.ContentProvider",
            "android.view.View",
            "androidx.fragment.app.Fragment"
        )
        for (supertype in supertypes) {
            val result = compile(
                "interface Player\n\nclass Impl : $supertype(), Player\n$REQUEST",
                folder.newFolder(),
                packages = classes
            )

            assertCreatedByAndroid(result)
        }
    }

    @Test
    fun `gives the application for a request of Context without building the class`() {
        val android = unmarked(
            "",
            mapOf(
                "android.content" to "abstract class Context",
                "android.app" to "open class Application : android.content.Context()"
            )
        )

        val result = compile(
            """
            class App : android.app.Application()

            class Screen {
                @Inject
                lateinit var context: android.content.Context
            }
            """,
            folder.newFolder("app"),
            library = android
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        assertEquals(
            "Screen.context -> androidContext() (com.ioc)",
            File(result.outputDirectory.parentFile, "report.txt").readText()
        )
    }

    @Test
    fun `lists several implementations`() {
        val result = build(
            """
            interface Player

            class AudioPlayer : Player

            class VideoPlayer : Player
            """
        )

        assertErrors(
            result,
            "Several implementations of test.Player: test.AudioPlayer, test.VideoPlayer. " +
                "Requested by Screen.player. Give all but one a qualifier."
        )
    }

    @Test
    fun `reports a missing implementation`() {
        val result = build("interface Player")

        assertErrors(
            result,
            "No implementation of test.Player. Requested by Screen.player. Add a class that implements it in a module with the com.ioc.di plugin."
        )
    }

    @Test
    fun `leaves an implementation with a qualifier to its qualifier`() {
        val result = build(
            """
            interface Player

            class AudioPlayer : Player

            @Qualifier
            annotation class Video

            @Video
            class VideoPlayer : Player
            """
        )

        assertBuilds(result, "test.AudioPlayer")
    }

    @Test
    fun `does not build a class with a qualifier without it`() {
        val result = compile(
            """
            @Qualifier
            annotation class Video

            @Video
            class Player

            class Screen {
                @Inject
                lateinit var player: Player
            }
            """,
            folder.root
        )

        assertErrors(
            result,
            "No implementation of test.Player. Requested by Screen.player. " +
                "Implementations with other qualifiers: @Video test.Player."
        )
    }

    @Test
    fun `prefers a provider to a class`() {
        val result = build(
            """
            interface Player

            class AudioPlayer : Player

            class VideoPlayer : Player

            @Dependency
            fun player(): Player = VideoPlayer()
            """
        )

        assertBuilds(result, "test.VideoPlayer")
    }

    @Test
    fun `replaces a main implementation with a test one`() {
        val library = compile(
            """
            interface Player

            class VideoPlayer : Player
            """,
            folder.newFolder("main"),
            graph = false,
            header = "package library"
        )

        val result = compile(
            "import library.Player\n\nclass FakePlayer : Player\n$REQUEST",
            folder.newFolder("test"),
            test = true,
            library = library
        )

        assertBuilds(result, "test.FakePlayer")
    }

    @Test
    fun `replaces a main class and a main provider with test classes`() {
        val library = compile(
            """
            open class Database

            interface Player

            class VideoPlayer : Player

            @Dependency
            fun player(): Player = VideoPlayer()
            """,
            folder.newFolder("main"),
            graph = false,
            header = "package library"
        )

        val result = compile(
            """
            import library.Database
            import library.Player

            class FakeDatabase : Database()

            class FakePlayer : Player

            class Screen {
                @Inject
                lateinit var player: Player

                @Inject
                lateinit var database: Database
            }
            """,
            folder.newFolder("test"),
            test = true,
            library = library
        )

        val screen = result.create("Screen")
        assertEquals("test.FakePlayer", screen.read("player").javaClass.name)
        assertEquals("test.FakeDatabase", screen.read("database").javaClass.name)
    }

    @Test
    fun `reports two test implementations`() {
        val result = compile(
            """
            interface Player

            class FirstPlayer : Player

            class SecondPlayer : Player
            """ + REQUEST,
            folder.root,
            test = true
        )

        assertErrors(
            result,
            "Several implementations of test.Player: test.FirstPlayer, test.SecondPlayer. " +
                "Requested by Screen.player. These classes of the test sources compete to be the fake. " +
                "Make the helpers private or anonymous, or give all but one a qualifier."
        )
    }

    @Test
    fun `finds implementations of a module that applies the plugin`() {
        val library = compile(
            """
            interface Player

            class VideoPlayer : Player
            """,
            folder.newFolder("library"),
            graph = false,
            header = "package library"
        )

        val result = compile(
            "import library.Player\n$REQUEST",
            folder.newFolder("app"),
            library = library
        )

        assertBuilds(result, "library.VideoPlayer")
    }
}
