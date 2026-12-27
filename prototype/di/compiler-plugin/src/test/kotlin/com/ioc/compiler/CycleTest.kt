@file:OptIn(ExperimentalCompilerApi::class)

package com.ioc.compiler

import com.tschuchort.compiletesting.KotlinCompilation
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val HINT = " Use Lazy<...> on one of these dependencies to break the cycle."

private const val LAYERS = 40

class CycleTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun assertCycles(code: String, vararg expected: String) {
        val result = compile(code, folder.root)

        assertEquals(result.messages, KotlinCompilation.ExitCode.COMPILATION_ERROR, result.exitCode)
        assertEquals(
            result.messages,
            expected.map { "e: $it$HINT" },
            result.messages.lines().filter { it.startsWith("e: ") }
        )
    }

    private fun assertBuilds(code: String) {
        val result = compile(code, folder.root)

        result.create("Screen")
    }

    @Test
    fun `reports a cycle through interfaces`() {
        assertCycles(
            """
            interface Player

            interface Playlist

            class PlayerImpl(val playlist: Playlist) : Player

            class PlaylistImpl(val player: Player) : Playlist

            class Screen {
                @Inject
                lateinit var player: Player
            }
            """,
            "Dependency cycle: test.PlayerImpl -> test.PlaylistImpl -> test.PlayerImpl. " +
                "Requested by Screen.player -> PlayerImpl.playlist -> PlaylistImpl.player."
        )
    }

    @Test
    fun `reports a cycle of singletons`() {
        assertCycles(
            """
            @Singleton
            class Player(val playlist: Playlist)

            @Singleton
            class Playlist(val player: Player)

            class Screen {
                @Inject
                lateinit var player: Player
            }
            """,
            "Dependency cycle: test.Player -> test.Playlist -> test.Player. " +
                "Requested by Screen.player -> Player.playlist -> Playlist.player."
        )
    }

    @Test
    fun `reports a class that needs itself`() {
        assertCycles(
            """
            class Node(val next: Node)

            class Screen {
                @Inject
                lateinit var node: Node
            }
            """,
            "Dependency cycle: test.Node -> test.Node. Requested by Screen.node -> Node.next."
        )
    }

    @Test
    fun `reports a long cycle entered from outside`() {
        assertCycles(
            """
            class Entry(val first: First)

            class First(val second: Second)

            class Second(val third: Third)

            class Third(val fourth: Fourth)

            class Fourth(val first: First)

            class Screen {
                @Inject
                lateinit var entry: Entry
            }
            """,
            "Dependency cycle: test.First -> test.Second -> test.Third -> test.Fourth -> test.First. " +
                "Requested by Screen.entry -> Entry.first -> First.second -> Second.third -> " +
                "Third.fourth -> Fourth.first."
        )
    }

    @Test
    fun `reports a cycle through qualified dependencies`() {
        assertCycles(
            """
            interface Repo

            @Qualifier("online")
            class Online(@Qualifier("offline") val other: Repo) : Repo

            @Qualifier("offline")
            class Offline(@Qualifier("online") val other: Repo) : Repo

            class Screen {
                @Inject
                @Qualifier("online")
                lateinit var repo: Repo
            }
            """,
            "Dependency cycle: test.Online -> test.Offline -> test.Online. " +
                "Requested by Screen.repo -> Online.other -> Offline.other."
        )
    }

    @Test
    fun `reports a wrapper that asks for its own interface`() {
        assertCycles(
            """
            interface Repo

            class Cached(val source: Repo) : Repo

            class Screen {
                @Inject
                lateinit var repo: Repo
            }
            """,
            "Dependency cycle: test.Cached -> test.Cached. Requested by Screen.repo -> Cached.source."
        )
    }

    @Test
    fun `reports two cycles at once`() {
        assertCycles(
            """
            class First(val second: Second)

            class Second(val first: First)

            class Third(val fourth: Fourth)

            class Fourth(val third: Third)

            class Screen {
                @Inject
                lateinit var first: First

                @Inject
                lateinit var third: Third
            }
            """,
            "Dependency cycle: test.First -> test.Second -> test.First. " +
                "Requested by Screen.first -> First.second -> Second.first.",
            "Dependency cycle: test.Third -> test.Fourth -> test.Third. " +
                "Requested by Screen.third -> Third.fourth -> Fourth.third."
        )
    }

    @Test
    fun `builds a diamond`() {
        assertBuilds(
            """
            class Database

            class Users(val database: Database)

            class Orders(val database: Database)

            class Screen {
                @Inject
                lateinit var users: Users

                @Inject
                lateinit var orders: Orders
            }
            """
        )
    }

    @Test
    fun `builds a wrapper over a qualified implementation`() {
        assertBuilds(
            """
            interface Repo

            @Qualifier("source")
            class Source : Repo

            class Cached(@Qualifier("source") val source: Repo) : Repo

            class Screen {
                @Inject
                lateinit var repo: Repo
            }
            """
        )
    }

    private fun layers(bottom: String): String {
        val layers = (0 until LAYERS - 1).joinToString("\n") {
            val next = it + 1
            return@joinToString "class A$it(val a: A$next, val b: B$next)\nclass B$it(val a: A$next, val b: B$next)"
        }
        val last = LAYERS - 1
        return "$layers\nclass A$last($bottom)\nclass B$last($bottom)\n" +
            "class Screen {\n    @Inject\n    lateinit var top: A0\n}"
    }

    @Test
    fun `builds forty doubled layers`() {
        val result = compile(layers(""), folder.root)

        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
    }

    @Test
    fun `reports a cycle under forty doubled layers`() {
        val loop = (0 until LAYERS).joinToString(" -> ") { "test.A$it" }
        val chain = (0 until LAYERS).joinToString(" -> ") { "A$it.a" }

        assertCycles(
            layers("val a: A0"),
            "Dependency cycle: $loop -> test.A0. Requested by Screen.top -> $chain."
        )
    }
}
