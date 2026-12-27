@file:OptIn(ExperimentalCompilerApi::class)

package com.ioc.compiler

import com.tschuchort.compiletesting.JvmCompilationResult
import com.tschuchort.compiletesting.KotlinCompilation
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.lang.reflect.InvocationTargetException

private const val REPOS = """
    @Qualifier
    annotation class Online

    @Qualifier
    annotation class Offline

    interface Repo

    @Online
    class OnlineRepo : Repo

    @Offline
    class OfflineRepo : Repo
"""

class QualifierTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun assertError(expected: String, code: String, packages: Map<String, String> = emptyMap()) {
        val result = compile(code, folder.root, packages = packages)

        assertEquals(result.messages, KotlinCompilation.ExitCode.COMPILATION_ERROR, result.exitCode)
        assertTrue(result.messages, result.messages.contains(expected))
    }

    private fun Any.type(name: String): String {
        return read(name).javaClass.name
    }

    private fun assertRepos(screen: Any) {
        assertEquals("test.OnlineRepo", screen.type("online"))
        assertEquals("test.OfflineRepo", screen.type("offline"))
        assertEquals("test.DefaultRepo", screen.type("repo"))
        assertEquals("test.OfflineRepo", screen.read("service").type("repo"))
    }

    private fun screen(target: String): String {
        return """
            $target
            @Qualifier
            annotation class Online

            $target
            @Qualifier
            annotation class Offline

            interface Repo

            class DefaultRepo : Repo

            @Qualifier("online")
            class OnlineRepo : Repo

            @Qualifier("offline")
            class OfflineRepo : Repo
        """
    }

    @Test
    fun `reads custom qualifiers without an explicit target from fields and constructor properties`() {
        val result = compile(
            REPOS.trimIndent() + "\n\n" + """
            class DefaultRepo : Repo

            class Service(@Offline val repo: Repo)

            class Screen {
                @Inject
                @Online
                lateinit var online: Repo

                @Inject
                @Offline
                lateinit var offline: Repo

                @Inject
                lateinit var repo: Repo

                @Inject
                lateinit var service: Service
            }
            """.trimIndent(),
            folder.root
        )

        assertRepos(result.create("Screen"))
    }

    @Test
    fun `reads qualifiers limited to fields, properties and parameters`() {
        val result = compile(
            """
            @Target(AnnotationTarget.CLASS, AnnotationTarget.FIELD)
            @Qualifier
            annotation class InField

            @Target(AnnotationTarget.CLASS, AnnotationTarget.PROPERTY)
            @Qualifier
            annotation class InProperty

            @Target(AnnotationTarget.CLASS, AnnotationTarget.VALUE_PARAMETER)
            @Qualifier
            annotation class InParameter

            interface Repo

            @InField
            class FieldRepo : Repo

            @InProperty
            class PropertyRepo : Repo

            @InParameter
            class ParameterRepo : Repo

            class Service(
                @InField val field: Repo,
                @InProperty val property: Repo,
                @InParameter parameter: Repo
            ) {
                val parameter = parameter
            }

            class Screen {
                @Inject
                @InField
                lateinit var field: Repo

                @Inject
                @InProperty
                lateinit var property: Repo

                @Inject
                lateinit var service: Service
            }
            """,
            folder.root
        )

        val screen = result.create("Screen")

        assertEquals("test.FieldRepo", screen.type("field"))
        assertEquals("test.PropertyRepo", screen.type("property"))
        assertEquals("test.FieldRepo", screen.read("service").type("field"))
        assertEquals("test.PropertyRepo", screen.read("service").type("property"))
        assertEquals("test.ParameterRepo", screen.read("service").type("parameter"))
    }

    @Test
    fun `matches a qualifier written directly by its value`() {
        val result = compile(
            screen("").trimIndent() + "\n\n" + """
            class Service(@Qualifier("offline") val repo: Repo)

            class Screen {
                @Inject
                @Qualifier("online")
                lateinit var online: Repo

                @Inject
                @Qualifier("offline")
                lateinit var offline: Repo

                @Inject
                lateinit var repo: Repo

                @Inject
                lateinit var service: Service
            }
            """.trimIndent(),
            folder.root
        )

        assertRepos(result.create("Screen"))
    }

    @Test
    fun `keeps qualifier arguments in the key`() {
        val result = compile(
            """
            enum class Size { SMALL, BIG }

            @Qualifier
            annotation class Named(val value: String, val size: Size = Size.SMALL)

            interface Repo

            @Named("a.b")
            class Dot : Repo

            @Named("a${'$'}{'${'$'}'}b")
            class Dollar : Repo

            @Named("a/b; [c] <d>\n\"e\"")
            class Symbols : Repo

            @Named("a.b", Size.BIG)
            class Big : Repo

            class Screen {
                @Inject
                @Named("a.b", Size.SMALL)
                lateinit var dot: Repo

                @Inject
                @Named("a${'$'}{'${'$'}'}b")
                lateinit var dollar: Repo

                @Inject
                @Named("a/b; [c] <d>\n\"e\"")
                lateinit var symbols: Repo

                @Inject
                @Named(size = Size.BIG, value = "a.b")
                lateinit var big: Repo
            }
            """,
            folder.root
        )

        val screen = result.create("Screen")

        assertEquals("test.Dot", screen.type("dot"))
        assertEquals("test.Dollar", screen.type("dollar"))
        assertEquals("test.Symbols", screen.type("symbols"))
        assertEquals("test.Big", screen.type("big"))
    }

    @Test
    fun `shares a qualified singleton`() {
        val result = compile(
            """
            interface Repo

            @Singleton
            @Qualifier("offline")
            class OfflineRepo : Repo

            class Screen {
                @Inject
                @Qualifier("offline")
                lateinit var first: Repo

                @Inject
                @Qualifier("offline")
                lateinit var second: OfflineRepo
            }
            """,
            folder.root
        )

        val screen = result.create("Screen")

        assertSame(screen.read("first"), screen.read("second"))
        assertSame(screen.read("first"), result.create("Screen").read("first"))
    }

    @Test
    fun `reads qualifiers of another module`() {
        val library = compile(
            """
            @Qualifier
            annotation class Named(val value: String = "cache")

            interface Repo

            @Named
            class CacheRepo : Repo

            @Named("web")
            class WebRepo : Repo

            class Service(@Named val cache: Repo, @Named("web") val web: Repo)

            @Target(AnnotationTarget.CLASS, AnnotationTarget.FIELD)
            @Qualifier
            annotation class InField

            @Target(AnnotationTarget.CLASS, AnnotationTarget.PROPERTY)
            @Qualifier
            annotation class InProperty

            @InField
            class FieldRepo : Repo

            @InProperty
            class PropertyRepo : Repo

            class Targeted(@InField val field: Repo, @InProperty val property: Repo)

            class Base {
                @Inject
                @Named("cache")
                lateinit var repo: Repo
            }
            """,
            folder.newFolder("library"),
            graph = false,
            name = "Library.kt"
        )
        assertEquals(library.messages, KotlinCompilation.ExitCode.OK, library.exitCode)

        val result = compile(
            """
            class Screen {
                @Inject
                lateinit var service: Service

                @Inject
                lateinit var base: Base

                @Inject
                lateinit var targeted: Targeted

                @Inject
                @Named
                lateinit var repo: Repo
            }
            """,
            folder.newFolder("app"),
            library = library
        )

        val screen = result.create("Screen")

        assertEquals("test.CacheRepo", screen.read("service").type("cache"))
        assertEquals("test.WebRepo", screen.read("service").type("web"))
        assertEquals("test.CacheRepo", screen.read("base").type("repo"))
        assertEquals("test.CacheRepo", screen.type("repo"))
        assertEquals("test.FieldRepo", screen.read("targeted").type("field"))
        assertEquals("test.PropertyRepo", screen.read("targeted").type("property"))
    }

    @Test
    fun `reports a missing qualified implementation and lists the other ones`() {
        assertError(
            "No implementation of @Offline test.Repo. Requested by Screen.repo. " +
                "Implementations with other qualifiers: @Online test.OnlineRepo, test.DefaultRepo.",
            """
            @Qualifier
            annotation class Online

            @Qualifier
            annotation class Offline

            interface Repo

            @Online
            class OnlineRepo : Repo

            class DefaultRepo : Repo

            class Screen {
                @Inject
                @Offline
                lateinit var repo: Repo
            }
            """
        )
    }

    @Test
    fun `does not give a qualified implementation to a request without a qualifier`() {
        assertError(
            "No implementation of test.Repo. Requested by Screen.repo. " +
                "Implementations with other qualifiers: @Offline test.OfflineRepo, @Online test.OnlineRepo.",
            REPOS.trimIndent() + "\n\n" + """
            class Screen {
                @Inject
                lateinit var repo: Repo
            }
            """.trimIndent()
        )
    }

    @Test
    fun `does not build a concrete class for a qualified request`() {
        assertError(
            "No implementation of @Qualifier(\"offline\") test.Database. Requested by Screen.database. " +
                "Add a @Qualifier(\"offline\") class that implements it in a module with the com.ioc.di plugin.",
            """
            class Database

            class Screen {
                @Inject
                @Qualifier("offline")
                lateinit var database: Database
            }
            """
        )
    }

    @Test
    fun `reports two implementations with the same qualifier`() {
        assertError(
            "Several implementations of @Named(\"water\") test.Repo: test.First, test.Second. " +
                "Requested by Screen.repo.",
            """
            @Qualifier
            annotation class Named(val value: String)

            interface Repo

            @Named("water")
            class Second : Repo

            @Named("water")
            class First : Repo

            class Screen {
                @Inject
                @Named("water")
                lateinit var repo: Repo
            }
            """
        )
    }

    @Test
    fun `reports two qualifiers on a field`() {
        assertError(
            "Several qualifiers on Screen.repo: @Offline, @Online.",
            REPOS.trimIndent() + "\n\n" + """
            class Screen {
                @Inject
                @Online
                @Offline
                lateinit var repo: Repo
            }
            """.trimIndent()
        )
    }

    @Test
    fun `reports two qualifiers on a constructor parameter`() {
        assertError(
            "Several qualifiers on Service.repo: @Offline, @Online.",
            REPOS.trimIndent() + "\n\n" + """
            class Service(@Online @Offline val repo: Repo)

            class Screen {
                @Inject
                lateinit var service: Service
            }
            """.trimIndent()
        )
    }

    @Test
    fun `reports two qualifiers on an implementation`() {
        assertError(
            "Several qualifiers on test.BothRepo: @Offline, @Online.",
            REPOS.trimIndent() + "\n\n" + """
            @Online
            @Offline
            class BothRepo : Repo
            """.trimIndent()
        )
    }

    @Test
    fun `replaces only the implementation with the same qualifier by a fake`() {
        val library = compile(
            REPOS,
            folder.newFolder("library"),
            graph = false,
            name = "Library.kt"
        )
        val directory = folder.newFolder("app")
        val result = compile(
            """
            @Offline
            class FakeRepo : Repo

            class Screen {
                @Inject
                @Online
                lateinit var online: Repo

                @Inject
                @Offline
                lateinit var offline: Repo
            }

            class Broken {
                @Inject
                lateinit var repo: Repo
            }
            """,
            directory,
            true,
            library
        )

        val screen = result.create("Screen")
        val failure = assertThrows(InvocationTargetException::class.java) {
            result.create("Broken")
        }

        assertEquals("test.OnlineRepo", screen.type("online"))
        assertEquals("test.FakeRepo", screen.type("offline"))
        val message = "No implementation of test.Repo. " +
            "Implementations with other qualifiers: @Offline test.FakeRepo, @Offline test.OfflineRepo, " +
            "@Online test.OnlineRepo."
        assertEquals(message, failure.cause?.message)
    }

    @Test
    fun `reports qualifiers and writes a readable graph`() {
        val result = compile(
            REPOS.trimIndent() + "\n\n" + """
            @Singleton
            class Database

            class Service(@Offline val repo: Repo, val database: Database)

            class Screen {
                @Inject
                @Online
                lateinit var online: Repo

                @Inject
                lateinit var service: Service
            }
            """.trimIndent(),
            folder.root
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        assertEquals(
            """
            Screen.online -> @Online OnlineRepo (test)
            Screen.service -> Service (test)
            Service.database -> Database (test)
            Service.repo -> @Offline OfflineRepo (test)
            """.trimIndent(),
            File(folder.root, "report.txt").readText()
        )
        assertEquals(
            """
            // Screen.online
            fun onlineRepo(): Repo = OnlineRepo()

            // Service.repo
            fun offlineRepo(): Repo = OfflineRepo()

            // Service.database
            // singleton
            val database: Database by lazy { Database() }

            // Screen.service
            fun service(): Service = Service(repo = offlineRepo(), database = database)

            """.trimIndent(),
            File(folder.root, "Graph.kt").readText()
        )
    }

    @Test
    fun `shows injected fields and broken requests in the readable graph of tests`() {
        val result = compile(
            """
            class Database

            class Service {
                @Inject
                lateinit var database: Database
            }

            interface Repo

            class Screen {
                @Inject
                lateinit var service: Service

                @Inject
                @Qualifier("a${'$'}{'${'$'}'}b")
                lateinit var repo: Repo
            }
            """,
            folder.root,
            true
        )

        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        assertEquals(
            """
            // Screen.repo
            fun repoQualifierAB(): Repo = error("No implementation of @Qualifier(\"a\${'$'}b\") test.Repo. Add a @Qualifier(\"a\${'$'}b\") class that implements it in a module with the com.ioc.di plugin.")

            // Service.database
            fun database(): Database = Database()

            // Screen.service
            fun service(): Service = Service().also { it.database = database() }

            """.trimIndent(),
            File(folder.root, "Graph.kt").readText()
        )
    }

    private fun library(code: String): JvmCompilationResult {
        val result = compile(code, folder.newFolder("library"), graph = false, name = "Library.kt")
        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
        return result
    }

    private fun privateProperty(target: String) {
        val library = library(
            """
            @Target(AnnotationTarget.CLASS, AnnotationTarget.$target)
            @Qualifier
            annotation class Hidden

            interface Repo

            class DefaultRepo : Repo

            @Hidden
            class HiddenRepo : Repo

            class Service(@Hidden private val repo: Repo) {
                val used: Repo
                    get() = repo
            }
            """
        )
        val result = compile(
            """
            class Screen {
                @Inject
                lateinit var service: Service
            }
            """,
            folder.newFolder("app"),
            library = library
        )

        assertEquals("test.HiddenRepo", result.create("Screen").read("service").type("used"))
    }

    @Test
    fun `reads a field qualifier on a private constructor property of another module`() {
        privateProperty("FIELD")
    }

    @Test
    fun `reads a property qualifier on a private constructor property of another module`() {
        privateProperty("PROPERTY")
    }

    @Test
    fun `reads a qualifier without a target on a private constructor property of another module`() {
        val library = library(
            """
            @Qualifier
            annotation class Offline

            interface Repo

            class DefaultRepo : Repo

            @Offline
            class OfflineRepo : Repo

            class Service(@Offline private val repo: Repo) {
                val used: Repo
                    get() = repo
            }
            """
        )
        val result = compile(
            """
            class Screen {
                @Inject
                lateinit var service: Service
            }
            """,
            folder.newFolder("app"),
            library = library
        )

        assertEquals("test.OfflineRepo", result.create("Screen").read("service").type("used"))
    }

    @Test
    fun `rejects a qualifier with source retention`() {
        assertError(
            "Qualifier test.Offline needs BINARY or RUNTIME retention, SOURCE is lost in other modules.",
            """
            @Retention(AnnotationRetention.SOURCE)
            @Qualifier
            annotation class Offline
            """
        )
    }

    private val typed = """
        @Qualifier
        annotation class Of<T>

        @Qualifier
        annotation class Kind(val type: kotlin.reflect.KClass<*>)

        interface Repo

        @Of<Int>
        class IntRepo : Repo

        @Of<String>
        class StringRepo : Repo

        @Kind(Array<Int>::class)
        class IntsRepo : Repo

        @Kind(Array<String>::class)
        class StringsRepo : Repo

        class Service(
            @Of<Int> val int: Repo,
            @Of<String> val string: Repo,
            @Kind(Array<Int>::class) val ints: Repo,
            @Kind(Array<String>::class) val strings: Repo
        )
    """

    private val typedScreen = """
        class Screen {
            @Inject
            lateinit var service: Service

            @Inject
            @Of<String>
            lateinit var string: Repo
        }
    """

    private fun assertTyped(screen: Any) {
        val service = screen.read("service")
        assertEquals("test.IntRepo", service.type("int"))
        assertEquals("test.StringRepo", service.type("string"))
        assertEquals("test.IntsRepo", service.type("ints"))
        assertEquals("test.StringsRepo", service.type("strings"))
        assertEquals("test.StringRepo", screen.type("string"))
    }

    @Test
    fun `keeps type arguments in the key`() {
        val result = compile(typed.trimIndent() + "\n\n" + typedScreen.trimIndent(), folder.root)

        assertTyped(result.create("Screen"))
    }

    @Test
    fun `keeps type arguments of another module in the key`() {
        val library = library(typed)
        val result = compile(typedScreen, folder.newFolder("app"), library = library)

        assertTyped(result.create("Screen"))
    }

    private val namesake = """
        interface Repo

        class DefaultRepo : Repo

        @Qualifier("off")
        class OfflineRepo : Repo

        class Service(repo: Repo) {
            val given = repo

            @Inject
            @Qualifier("off")
            lateinit var repo: Repo
        }

        class Wrapper(repo: Repo) {
            val given = repo

            @Qualifier("off")
            val repo: String = ""
        }
    """

    private val namesakeScreen = """
        class Screen {
            @Inject
            lateinit var service: Service

            @Inject
            lateinit var wrapper: Wrapper
        }
    """

    private fun assertNamesake(screen: Any) {
        assertEquals("test.DefaultRepo", screen.read("service").type("given"))
        assertEquals("test.OfflineRepo", screen.read("service").type("repo"))
        assertEquals("test.DefaultRepo", screen.read("wrapper").type("given"))
    }

    @Test
    fun `does not give a parameter the qualifier of a property with the same name`() {
        val result = compile(namesake.trimIndent() + "\n\n" + namesakeScreen.trimIndent(), folder.root)

        assertNamesake(result.create("Screen"))
    }

    @Test
    fun `does not give a parameter of another module the qualifier of a property with the same name`() {
        val library = library(namesake)
        val result = compile(namesakeScreen, folder.newFolder("app"), library = library)

        assertNamesake(result.create("Screen"))
    }

    @Test
    fun `accepts a qualifier of two chars for one code point`() {
        val result = compile(
            """
            interface Repo

            @Qualifier("🔥")
            class HotRepo : Repo

            class Screen {
                @Inject
                @Qualifier("🔥")
                lateinit var repo: Repo
            }
            """,
            folder.root
        )

        assertEquals("test.HotRepo", result.create("Screen").type("repo"))
    }

    private val online = mapOf(
        "first" to """
            @Qualifier
            annotation class Online
        """,
        "second" to """
            @Qualifier
            annotation class Online
        """
    )

    @Test
    fun `prints full names of namesake qualifiers in a missing implementation`() {
        assertError(
            "No implementation of @first.Online test.Repo. Requested by Screen.repo. " +
                "Implementations with other qualifiers: @second.Online test.OnlineRepo.",
            """
            interface Repo

            @second.Online
            class OnlineRepo : Repo

            class Screen {
                @Inject
                @first.Online
                lateinit var repo: Repo
            }
            """,
            online
        )
    }

    @Test
    fun `prints full names of namesake qualifiers on one place`() {
        assertError(
            "Several qualifiers on Screen.repo: @first.Online, @second.Online.",
            """
            interface Repo

            class Screen {
                @Inject
                @first.Online
                @second.Online
                lateinit var repo: Repo
            }
            """,
            online
        )
    }

    private fun assertDefaultKept(declaration: String) {
        val code = """
            $declaration

            interface Repo

            @Kind
            class DefaultRepo : Repo

            @Kind(Int::class)
            class IntRepo : Repo

            class Service(@Kind val repo: Repo)
        """
        val screen = """
            class Screen {
                @Inject
                @Kind
                lateinit var repo: Repo

                @Inject
                lateinit var service: Service
            }
        """
        val result = compile(screen, folder.newFolder("app"), library = library(code))

        assertEquals("test.DefaultRepo", result.create("Screen").type("repo"))
        assertEquals("test.DefaultRepo", result.create("Screen").read("service").type("repo"))
    }

    @Test
    fun `reads a generic class in a default of a qualifier of another module`() {
        assertDefaultKept(
            """
            @Qualifier
            annotation class Kind(val type: kotlin.reflect.KClass<*> = List::class)
            """
        )
    }

    @Test
    fun `reads an own generic class in a default of a qualifier of another module`() {
        assertDefaultKept(
            """
            class Box<T>

            @Qualifier
            annotation class Kind(val type: kotlin.reflect.KClass<*> = Box::class)
            """
        )
    }

    private fun assertLostDefault(code: String) {
        val result = compile(code, folder.newFolder("library"), graph = false, name = "Library.kt")

        assertEquals(result.messages, KotlinCompilation.ExitCode.COMPILATION_ERROR, result.exitCode)
        assertTrue(
            result.messages,
            result.messages.contains(
                "The default of test.Kind.type is lost in other modules. " +
                    "Remove it and pass the value explicitly."
            )
        )
    }

    @Test
    fun `rejects an array class in a default of a qualifier`() {
        assertLostDefault(
            """
            @Qualifier
            annotation class Kind(val type: kotlin.reflect.KClass<*> = Array<Int>::class)
            """
        )
    }

    @Test
    fun `rejects an array class inside an array in a default of a qualifier`() {
        assertLostDefault(
            """
            @Qualifier
            annotation class Kind(val type: Array<kotlin.reflect.KClass<*>> = [Int::class, Array<Int>::class])
            """
        )
    }

    @Test
    fun `rejects a generic annotation in a default of a qualifier`() {
        assertLostDefault(
            """
            annotation class Of<T>

            @Qualifier
            annotation class Kind(val type: Of<Int> = Of<Int>())
            """
        )
    }

    @Test
    fun `rejects an array class in a nested annotation in a default of a qualifier`() {
        assertLostDefault(
            """
            annotation class Nested(val type: kotlin.reflect.KClass<*>)

            @Qualifier
            annotation class Kind(val type: Nested = Nested(Array<Int>::class))
            """
        )
    }

    @Test
    fun `reads explicit generic annotations and array classes of another module`() {
        val library = library(
            """
            annotation class Of<T>

            @Qualifier
            annotation class Kind(val of: Of<*>, val types: Array<kotlin.reflect.KClass<*>>)

            interface Repo

            @Kind(Of<Int>(), [Array<Int>::class])
            class IntRepo : Repo

            @Kind(Of<String>(), [Array<Int>::class])
            class StringRepo : Repo

            @Kind(Of<Int>(), [Array<String>::class])
            class StringsRepo : Repo

            class Service(@Kind(Of<String>(), [Array<Int>::class]) val repo: Repo)
            """
        )
        val result = compile(
            """
            class Screen {
                @Inject
                @Kind(Of<Int>(), [Array<String>::class])
                lateinit var repo: Repo

                @Inject
                lateinit var service: Service
            }
            """,
            folder.newFolder("app"),
            library = library
        )

        assertEquals("test.StringsRepo", result.create("Screen").type("repo"))
        assertEquals("test.StringRepo", result.create("Screen").read("service").type("repo"))
    }
}
