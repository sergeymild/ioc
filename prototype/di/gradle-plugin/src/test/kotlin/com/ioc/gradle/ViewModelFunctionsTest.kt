package com.ioc.gradle

import org.gradle.testkit.runner.TaskOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

private const val GENERATED = "feature/build/generated/ioc-view-models/main"
private const val OTHER_DATA = "import fixture.api.Filter\nimport fixture.api.Number\nimport fixture.api.Tab\n" +
    "import fixture.feature.injectUserViewModel"
private val LIFECYCLE = "api(\"androidx.lifecycle:lifecycle-viewmodel:${System.getProperty("lifecycleVersion")}\")"

class ViewModelFunctionsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var root: File
    private lateinit var project: Fixture

    @Before
    fun create() {
        root = folder.newFolder("functions").canonicalFile
        project = Fixture(root)
        project.create()
        val repo = System.getProperty("repo")
        val kotlinVersion = System.getProperty("kotlinVersion")
        project.write(
            "settings.gradle.kts",
            """
            dependencyResolutionManagement {
                repositories {
                    maven(url = "$repo")
                    google()
                    mavenCentral()
                }
            }
            include(":api", ":data", ":wiring", ":feature", ":app")
            """
        )
        project.write(
            "build.gradle.kts",
            """
            buildscript {
                repositories {
                    maven(url = "$repo")
                    google()
                    mavenCentral()
                }
                dependencies {
                    classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:$kotlinVersion")
                    classpath("org.jetbrains.kotlin:compose-compiler-gradle-plugin:$kotlinVersion")
                    classpath("com.ioc:gradle-plugin:$VERSION")
                }
            }
            """
        )
        val lifecycleVersion = System.getProperty("lifecycleVersion")
        composeModule(
            "feature",
            "api(project(\":api\"))\n" +
                "                api(\"androidx.lifecycle:lifecycle-viewmodel:$lifecycleVersion\")"
        )
        composeModule(
            "app",
            "implementation(project(\":feature\"))\n                implementation(project(\":wiring\"))",
            "ioc { graph.set(true) }"
        )
        project.write("api/src/main/kotlin/UserId.kt", "package fixture.api\n\nclass UserId(val value: String)")
    }

    @Test
    fun `generates the function, follows the ViewModel and removes it with its data`() {
        model("val feature: Feature,\n    val userId: String,\n    val page: Int = 0")
        caller("injectUserViewModel(\"1\")")
        val result = project.compile()

        assertEquals(TaskOutcome.SUCCESS, result.task(":feature:generateMainIocViewModels")?.outcome)
        assertNull(result.task(":wiring:generateMainIocViewModels"))
        assertEquals(
            """
            @file:Suppress("DEPRECATION", "DEPRECATION_ERROR", "OPT_IN_USAGE", "OPT_IN_USAGE_ERROR")

            package fixture.feature

            @kotlin.OptIn(com.ioc.GeneratedInjectApi::class)
            @androidx.compose.runtime.Composable
            @com.ioc.PassedArguments("userId", "page")
            public fun injectUserViewModel(
                userId: String,
                page: Int = 0,
                key: String? = null
            ): fixture.feature.UserViewModel {
                return com.ioc.injectGenerated<fixture.feature.UserViewModel>(userId, page, key = key)
            }

            """.trimIndent(),
            generated().single().readText()
        )
        assertEquals(
            listOf(
                "Body.injectUserViewModel -> UserViewModel (fixture.feature), ViewModel",
                "UserViewModel.feature -> Feature (fixture.feature)",
                "UserViewModel.page -> value of the screen",
                "UserViewModel.userId -> value of the screen"
            ),
            project.report()
        )

        model("val userId: String,\n    val feature: Feature,\n    val tab: String")
        caller("injectUserViewModel(\"1\", \"orders\")")
        step(
            "UserViewModel.feature -> Feature (fixture.feature)",
            "UserViewModel.tab -> value of the screen",
            "UserViewModel.userId -> value of the screen",
            "Body.injectUserViewModel -> UserViewModel (fixture.feature), ViewModel"
        )

        model("val feature: Feature")
        caller("inject<UserViewModel>()", "import com.ioc.inject")
        step(
            "Body.model -> UserViewModel (fixture.feature), ViewModel",
            "UserViewModel.feature -> Feature (fixture.feature)"
        )
        assertEquals(emptyList<File>(), generated())
    }

    @Test
    fun `takes the data of the module and of other packages, leaves the rest to the graph`() {
        project.write(
            "feature/src/main/kotlin/Data.kt",
            """
            package fixture.feature.data

            import com.ioc.Dependency
            import com.ioc.Qualifier

            enum class Tab { INFO, ORDERS }

            data class Filter(val query: String)

            data class Title(val text: String)

            @Qualifier
            annotation class Address

            @Dependency
            fun title(): Title = Title("Users")

            @Dependency
            @Address
            fun address(): String = "address"
            """
        )
        project.write(
            "feature/src/main/kotlin/UserViewModel.kt",
            """
            package fixture.feature

            import androidx.lifecycle.ViewModel
            import fixture.feature.data.Address
            import fixture.feature.data.Filter
            import fixture.feature.data.Tab
            import fixture.feature.data.Title

            private const val FIRST = 1

            class UserViewModel(
                val feature: Feature,
                val tab: Tab,
                @Address val address: String,
                val filter: Filter?,
                val title: Title,
                val names: List<String>,
                val done: (Int) -> Unit,
                val order: Tab = Tab.INFO,
                val limit: Int = LIMIT,
                val first: Int = FIRST,
                val word: String = feature.toString()
            ) : ViewModel() {
                companion object {
                    const val LIMIT = 10
                }
            }

            class Defaults(val page: Int = 0) : ViewModel()

            class Plain(val id: String)
            """
        )
        project.compile()

        assertEquals(
            """
            @file:Suppress("DEPRECATION", "DEPRECATION_ERROR", "OPT_IN_USAGE", "OPT_IN_USAGE_ERROR")

            package fixture.feature

            @kotlin.OptIn(com.ioc.GeneratedInjectApi::class)
            @androidx.compose.runtime.Composable
            @com.ioc.PassedArguments("tab", "filter", "names", "done", "order")
            public fun injectUserViewModel(
                tab: fixture.feature.data.Tab,
                filter: fixture.feature.data.Filter?,
                names: List<String>,
                done: (Int) -> Unit,
                order: fixture.feature.data.Tab = fixture.feature.data.Tab.INFO,
                key: String? = null
            ): fixture.feature.UserViewModel {
                return com.ioc.injectGenerated<fixture.feature.UserViewModel>(tab, filter, names, done, order, key = key)
            }

            """.trimIndent(),
            generated().single().readText()
        )
    }

    @Test
    fun `builds the ViewModel for a call in a library module only while it is there`() {
        model("val userId: String")
        caller("error(\"\")", "")
        screen("error(\"\")")
        project.compile()
        assertEquals(emptyList<String>(), project.report())

        screen("injectUserViewModel(\"1\")")
        step(
            "Panel.injectUserViewModel -> UserViewModel (fixture.feature), ViewModel",
            "UserViewModel.userId -> value of the screen"
        )

        screen("error(\"\")")
        step()
    }

    @Test
    fun `takes the data and follows the base classes of other modules of the build`() {
        val lifecycle = "androidx.lifecycle:lifecycle-viewmodel:" + System.getProperty("lifecycleVersion")
        jvmModule("api", "api(\"$lifecycle\")")
        jvmModule("data", "api(project(\":api\"))")
        composeModule("feature", "api(project(\":data\"))")
        project.write(
            "api/src/main/kotlin/Models.kt",
            """
            package fixture.api

            import androidx.lifecycle.ViewModel

            abstract class CoreViewModel : ViewModel()

            enum class Tab { INFO, ORDERS }

            data class Filter(val page: Int = 0)

            @JvmInline
            value class Number(val value: Int)
            """
        )
        project.write(
            "data/src/main/kotlin/BaseViewModel.kt",
            "package fixture.data\n\nabstract class BaseViewModel : fixture.api.CoreViewModel()"
        )
        orders("data class Filter(val page: Int = 0)")
        caller("injectUserViewModel(Tab.INFO, Filter(), Number(1))", OTHER_DATA)
        project.compile()

        assertEquals(
            """
            @file:Suppress("DEPRECATION", "DEPRECATION_ERROR", "OPT_IN_USAGE", "OPT_IN_USAGE_ERROR")

            package fixture.feature

            @kotlin.OptIn(com.ioc.GeneratedInjectApi::class)
            @androidx.compose.runtime.Composable
            @com.ioc.PassedArguments("tab", "filter", "number")
            public fun injectUserViewModel(
                tab: fixture.api.Tab,
                filter: fixture.api.Filter,
                number: fixture.api.Number,
                key: String? = null
            ): fixture.feature.UserViewModel {
                return com.ioc.injectGenerated<fixture.feature.UserViewModel>(tab, filter, number, key = key)
            }

            """.trimIndent(),
            generated().single().readText()
        )

        orders("class Filter(val page: Int = 0)")
        caller("injectUserViewModel(Tab.INFO, Number(1))", OTHER_DATA)
        step(
            "Body.injectUserViewModel -> UserViewModel (fixture.feature), ViewModel",
            "Filter.page -> default",
            "UserViewModel.filter -> Filter (fixture.api)",
            "UserViewModel.number -> value of the screen",
            "UserViewModel.tab -> value of the screen"
        )

        caller("error(\"\")", "")
        step()
    }

    @Test
    fun `fails on data of a module without the plugin that the function cannot take`() {
        project.write(
            "settings.gradle.kts",
            File(root, "settings.gradle.kts").readText() + "include(\":plain\")"
        )
        project.write("plain/build.gradle.kts", "plugins {\n    `java-library`\n    id(\"org.jetbrains.kotlin.jvm\")\n}")
        project.write("plain/src/main/kotlin/Filter.kt", "package fixture.plain\n\ndata class Filter(val page: Int = 0)")
        composeModule("feature", "api(project(\":plain\"))\n                api(project(\":api\"))\n                $LIFECYCLE")
        model("val userId: String,\n    val filter: fixture.plain.Filter")
        caller("injectUserViewModel(\"1\")")

        val errors = project.compileAndFail().output.lines().filter { it.startsWith("e: ") }

        assertEquals(
            listOf(
                "e: UserViewModel.filter is the data class fixture.plain.Filter, " +
                    "the generated function cannot take it. " +
                    "Requested by Body.injectUserViewModel -> UserViewModel.filter. " +
                    "It takes an enum, data or value class only from Kotlin sources of the project's modules " +
                    "with the com.ioc.di plugin. Declare it there, or return it from a @Dependency function or property."
            ),
            errors
        )
    }

    @Test
    fun `builds with the opt-ins of the file and takes a parameter named key`() {
        project.write(
            "feature/src/main/kotlin/Early.kt",
            "package fixture.feature\n\n@RequiresOptIn\nannotation class Early\n\n@Early\nclass Shape"
        )
        project.write(
            "feature/src/main/kotlin/UserViewModel.kt",
            """
            @file:OptIn(Early::class)

            package fixture.feature

            import androidx.lifecycle.ViewModel

            @OptIn(ExperimentalStdlibApi::class)
            class UserViewModel(val key: String, val shapes: List<Shape>) : ViewModel()
            """
        )
        caller("injectUserViewModel(\"1\", emptyList(), viewModelKey = \"a\")")
        project.write(
            "app/src/main/kotlin/Body.kt",
            "@file:OptIn(fixture.feature.Early::class)\n\n" + File(root, "app/src/main/kotlin/Body.kt").readText()
        )

        project.compile()

        assertEquals(
            listOf(
                "Body.injectUserViewModel -> UserViewModel (fixture.feature), ViewModel",
                "UserViewModel.key -> value of the screen",
                "UserViewModel.shapes -> value of the screen"
            ),
            project.report()
        )
    }

    @Test
    fun `explains at the call that two ViewModels would get one function name`() {
        project.write(
            "feature/src/main/kotlin/UserViewModel.kt",
            """
            package fixture.feature

            import androidx.lifecycle.ViewModel

            class OuterModel(val id: String) : ViewModel()

            class Outer {
                class Model(val id: Int) : ViewModel()
            }
            """
        )
        project.write(
            "app/src/main/kotlin/Body.kt",
            "package fixture.app\n\nimport fixture.feature.injectOuterModel\n\nfun body(): Nothing = injectOuterModel(\"1\")"
        )

        val errors = project.compileAndFail().output.lines().filter { it.startsWith("e: ") }

        val body = File(root, "app/src/main/kotlin/Body.kt")
        assertEquals(
            listOf(
                "e: file://${body.path}:5:23 'fun injectOuterModel(vararg arguments: Any?): Nothing' is deprecated. " +
                    "injectOuterModel() is not generated, fixture.feature.Outer.Model and fixture.feature.OuterModel " +
                    "would both get this name. Rename one of them."
            ),
            errors
        )
    }

    @Test
    fun `never breaks the build with a function that nobody calls`() {
        project.write("settings.gradle.kts", File(root, "settings.gradle.kts").readText() + "include(\":plain\")")
        project.write(
            "plain/src/main/kotlin/Plain.kt",
            """
            package fixture.plain

            import com.ioc.Qualifier

            annotation class StringRes

            class Tab

            @RequiresOptIn
            annotation class ExtMarker

            @Qualifier
            annotation class ExtUrl
            """
        )
        project.write(
            "plain/src/main/kotlin/Compat.kt",
            """
            package fixture.plain.compat

            import kotlin.reflect.KClass

            annotation class OptIn(vararg val markerClass: KClass<out Annotation>)
            """
        )
        project.write(
            "plain/build.gradle.kts",
            "plugins {\n    `java-library`\n    id(\"org.jetbrains.kotlin.jvm\")\n}\n\n" +
                "dependencies {\n    implementation(\"com.ioc:runtime:$VERSION\")\n}"
        )
        project.write(
            "feature/src/main/kotlin/OptIns.kt",
            """
            package fixture.feature

            import androidx.lifecycle.ViewModel
            import com.ioc.Dependency
            import fixture.plain.ExtMarker
            import fixture.plain.ExtUrl
            import fixture.plain.compat.OptIn

            @RequiresOptIn
            @Target(AnnotationTarget.CLASS)
            annotation class OnlyClass

            @OnlyClass
            class Targeted(val id: String) : ViewModel()

            @ExperimentalStdlibApi
            class Std(val id: String) : ViewModel()

            @kotlin.OptIn(markerClass = [ExperimentalStdlibApi::class])
            class Arr(val id: String) : ViewModel()

            @OptIn(ExperimentalStdlibApi::class)
            class Compat(val id: String) : ViewModel()

            @OptIn(markerClass = [ExperimentalStdlibApi::class])
            class CompatArr(val id: String) : ViewModel()

            @ExtMarker
            class External(val id: String) : ViewModel()

            @ExtMarker
            class ExtShape

            @kotlin.OptIn(ExtMarker::class)
            class ExtParam(val run: (ExtShape) -> Unit) : ViewModel()

            @Dependency
            @ExtUrl
            fun url(): String = "x"

            class Url(val id: String) : ViewModel()

            enum class Mode { TOP }

            abstract class Mid : Base()

            class Deep(val id: String, val mode: Mode) : Mid()
            """
        )
        composeModule(
            "feature",
            "api(project(\":plain\"))\n                $LIFECYCLE",
            """
            abstract class Generate : DefaultTask() {
                @get:OutputDirectory
                abstract val output: DirectoryProperty

                @TaskAction
                fun generate() {
                    output.file("Generated.kt").get().asFile.writeText("package fixture.gen\n\nenum class Generated { A }")
                }
            }

            val generate = tasks.register<Generate>("generateKotlin") {
                output.set(layout.projectDirectory.dir("src/generated"))
            }

            kotlin {
                compilerOptions.allWarningsAsErrors.set(true)
                sourceSets.named("main") {
                    kotlin.exclude("**/old/**")
                    kotlin.srcDir(generate.flatMap { it.output })
                }
                target.compilations.create("integrationTest") {
                    associateWith(target.compilations.getByName("main"))
                }
            }
            """
        )
        project.write(
            "feature/src/main/kotlin/old/Old.kt",
            "package fixture.old\n\nclass Excluded(val id: String) : androidx.lifecycle.ViewModel()"
        )
        project.write(
            "feature/src/main/kotlin/Cases.kt",
            """
            package fixture.feature

            import androidx.compose.runtime.Composable
            import androidx.lifecycle.ViewModel
            import com.ioc.Dependency
            import fixture.gen.Generated
            import fixture.plain.StringRes
            import fixture.plain.Tab
            import kotlin.time.Duration

            typealias Root = ViewModel

            const val SIZE = 99

            val key: String = "top"

            @RequiresOptIn
            annotation class Early

            @Early
            class Marked(val id: String) : ViewModel()

            class Holder {
                companion object {
                    class Model(val id: String) : ViewModel()
                }
            }

            @Deprecated("old", level = DeprecationLevel.ERROR)
            class Old(val id: String) : ViewModel()

            @Deprecated("older")
            class Older(val id: String) : ViewModel()

            abstract class Base : ViewModel() {
                enum class Mode { A }

                companion object {
                    const val PAGE = 1
                    const val SIZE = 1
                }
            }

            class Inherited(val id: String, val mode: Mode, val modes: List<Mode> = emptyList()) : Base()

            class Silent(val id: String, val page: Int = PAGE, val size: Int = SIZE) : Base()

            class Limited(val id: String, val limit: Int = LIMIT) : ViewModel() {
                private companion object {
                    const val LIMIT = 10
                }
            }

            @Early
            data class Shape(val side: Int)

            class Shaped @OptIn(Early::class) constructor(val shape: Shape) : ViewModel()

            private typealias Done = () -> Unit

            class Aliased(val id: String, val done: Done) : ViewModel()

            class Aliases(val id: String) : Root()

            class Named(val viewModel: String) : ViewModel()

            class Keyed(val id: String, val word: String = key) : ViewModel()

            class Clash(val id: String, val tab: Tab) : ViewModel() {
                enum class Tab { A }
            }

            class Imported(val id: String, val tab: fixture.plain.Tab) : ViewModel()

            class Owned(val id: String) : ViewModel()

            fun injectOwned(id: String): String {
                return id
            }

            class Literals(
                val id: String,
                val count: Int = -1,
                val word: String = "x",
                val missing: String? = null,
                val mode: Base.Mode = Base.Mode.A,
                val page: Int = Base.PAGE,
                val names: List<String> = emptyList(),
                val time: Long = System.currentTimeMillis()
            ) : ViewModel()

            class Annotated(val id: String, @JvmField val field: String, @StringRes val title: Int) : ViewModel()

            data class Title(val text: String)

            @Dependency
            fun title() = Title("graph")

            class Titled(val id: String, val title: Title) : ViewModel()

            class Timed(val timeout: Duration, val pages: IntRange) : ViewModel()

            class Slots(val content: @Composable () -> Unit) : ViewModel()

            class FromTask(val kind: Generated) : ViewModel()
            """
        )
        project.write(
            "feature/src/integrationTest/kotlin/Check.kt",
            """
            package fixture.feature

            open class First : Second()

            open class Second : First()

            class Looped(val id: String) : First()

            class Check(val mode: Base.Mode) : androidx.lifecycle.ViewModel()
            """
        )

        project.compile()
        project.run(":feature:generateIntegrationTestIocViewModels")

        assertEquals(
            mapOf(
                "Aliases" to listOf("id"),
                "Annotated" to listOf("id", "field", "title"),
                "Arr" to listOf("id"),
                "Clash" to listOf("id", "tab"),
                "Compat" to listOf("id"),
                "CompatArr" to listOf("id"),
                "Deep" to listOf("id", "mode"),
                "ExtParam" to listOf("run"),
                "External" to listOf("id"),
                "FromTask" to listOf("kind"),
                "Holder.Companion.Model" to listOf("id"),
                "Imported" to listOf("id"),
                "Inherited" to listOf("id", "mode", "modes"),
                "Keyed" to listOf("id"),
                "Limited" to listOf("id"),
                "Literals" to listOf("id", "count", "word", "missing", "mode", "page", "names"),
                "Marked" to listOf("id"),
                "Named" to listOf("viewModel"),
                "Old" to listOf("id"),
                "Older" to listOf("id"),
                "Shaped" to listOf("shape"),
                "Silent" to listOf("id"),
                "Slots" to listOf("content"),
                "Std" to listOf("id"),
                "Targeted" to listOf("id"),
                "Timed" to listOf("timeout", "pages"),
                "Titled" to listOf("id"),
                "Url" to listOf("id")
            ),
            passed(GENERATED)
        )
        assertEquals(mapOf("Check" to listOf("mode")), passed("feature/build/generated/ioc-view-models/integrationTest"))
        assertEquals(
            listOf("    mode: fixture.feature.Base.Mode,"),
            File(root, "$GENERATED/fixture.feature.DeepInjections.kt").readLines().filter { "mode:" in it }
        )
        assertEquals(
            """
            @file:Suppress("DEPRECATION", "DEPRECATION_ERROR", "OPT_IN_USAGE", "OPT_IN_USAGE_ERROR")

            package fixture.feature

            @kotlin.OptIn(com.ioc.GeneratedInjectApi::class)
            @androidx.compose.runtime.Composable
            @com.ioc.PassedArguments("id", "count", "word", "missing", "mode", "page", "names")
            public fun injectLiterals(
                id: String,
                count: Int = -1,
                word: String = "x",
                missing: String? = null,
                mode: fixture.feature.Base.Mode = fixture.feature.Base.Mode.A,
                page: Int = fixture.feature.Base.PAGE,
                names: List<String> = emptyList(),
                key: String? = null
            ): fixture.feature.Literals {
                return com.ioc.injectGenerated<fixture.feature.Literals>(id, count, word, missing, mode, page, names, key = key)
            }

            """.trimIndent(),
            File(root, "$GENERATED/fixture.feature.LiteralsInjections.kt").readText()
        )
    }

    @Test
    fun `publishes JVM and Multiplatform libraries without the sources of the build`() {
        project.write("settings.gradle.kts", File(root, "settings.gradle.kts").readText() + "include(\":shared\")")
        val repositories = """
            repositories {
                maven {
                    name = "local"
                    url = uri(rootProject.layout.projectDirectory.dir("published"))
                }
            }
        """
        composeModule(
            "feature",
            "api(project(\":api\"))\n                $LIFECYCLE",
            """
            apply(plugin = "maven-publish")

            group = "fixture"
            version = "1.0"

            configure<PublishingExtension> {
                $repositories
                publications.create<MavenPublication>("maven") { from(components["java"]) }
            }

            kotlin { explicitApi() }
            """
        )
        jvmModule("api", "")
        project.write("api/build.gradle.kts", File(root, "api/build.gradle.kts").readText() + "group = \"fixture\"")
        project.write(
            "shared/build.gradle.kts",
            """
            plugins {
                id("org.jetbrains.kotlin.multiplatform")
                id("org.jetbrains.kotlin.plugin.compose")
                id("com.ioc.di")
                `maven-publish`
            }

            group = "fixture"
            version = "1.0"

            publishing {
                $repositories
            }

            kotlin {
                jvm()
                explicitApi()
                sourceSets.commonMain.dependencies {
                    api("androidx.compose.runtime:runtime:${System.getProperty("composeVersion")}")
                    $LIFECYCLE
                }
            }
            """
        )
        project.write(
            "shared/src/commonMain/kotlin/SharedViewModel.kt",
            "package fixture.shared\n\nimport androidx.lifecycle.ViewModel\n\n" +
                "public class SharedViewModel(public val id: String) : ViewModel()"
        )
        project.write("api/src/main/kotlin/UserId.kt", "package fixture.api\n\npublic class UserId")
        project.write(
            "feature/src/main/kotlin/Feature.kt",
            "package fixture.feature\n\npublic class Feature"
        )
        project.write(
            "feature/src/main/kotlin/UserViewModel.kt",
            "package fixture.feature\n\nimport androidx.lifecycle.ViewModel\n\n" +
                "public class UserViewModel(public val id: String) : ViewModel()"
        )
        caller("error(\"\")", "")

        project.run(":feature:publishAllPublicationsToLocalRepository")
        project.run(":shared:publishAllPublicationsToLocalRepository")

        val modules = File(root, "published").walkTopDown().filter { it.extension == "module" }.toList()
        assertEquals(
            listOf("feature-1.0.module", "shared-1.0.module", "shared-jvm-1.0.module"),
            modules.map { it.name }.sorted()
        )
        assertEquals(emptyList<File>(), modules.filter { "iocSources" in it.readText() })
    }

    @Test
    fun `leaves a wrong argument type to Kotlin at the line of the caller`() {
        model("val userId: String")
        caller("injectUserViewModel(1)")

        val errors = project.compileAndFail().output.lines().filter { it.startsWith("e: ") }

        val body = File(root, "app/src/main/kotlin/Body.kt")
        assertEquals(
            listOf(
                "e: file://${body.path}:9:53 Argument type mismatch: " +
                    "actual type is 'Int', but 'String' was expected."
            ),
            errors
        )
    }

    @Test
    fun `reads only what can change a function and follows every change of it`() {
        val lifecycle = "androidx.lifecycle:lifecycle-viewmodel:" + System.getProperty("lifecycleVersion")
        jvmModule("api", "api(\"$lifecycle\")")
        jvmModule("data", "api(project(\":api\"))")
        composeModule("feature", "api(project(\":data\"))")
        project.write(
            "api/src/main/kotlin/Root.kt",
            "package fixture.api\n\nimport androidx.lifecycle.ViewModel\n\nabstract class Root : ViewModel()"
        )
        project.write("api/src/main/kotlin/Key.kt", "package fixture.api\n\ndata class Key(val value: String)")
        project.write("api/src/main/kotlin/Ident.kt", "package fixture.api\n\ntypealias Ident = Key")
        project.write(
            "data/src/main/kotlin/Middle.kt",
            "package fixture.data\n\nabstract class Middle : fixture.api.Root()"
        )
        project.write(
            "feature/src/main/kotlin/Parent.kt",
            "package fixture.feature\n\nimport fixture.data.Middle as Above\n\ntypealias Parent = Above"
        )
        project.write(
            "feature/src/main/kotlin/UserViewModel.kt",
            """
            package fixture.feature

            import fixture.api.Ident

            /* class Before { ( */
            // class Comment : ViewModel(
            private const val TEXT = "class Text(val id: String) : ViewModel() { /*"
            private const val BRACE = '{'
            private val RAW = ${"\"\"\""}
                /* "
            ${"\"\"\""}

            class UserViewModel(
                val id: Ident,
                val tags: Array<String> = emptyArray()
            ) : Parent()
            """
        )
        project.write(
            "feature/src/main/kotlin/Own.kt",
            "package fixture.feature\n\n" +
                "fun <T> emptyArray(): Array<T> = error(\"\")"
        )
        val unrelated = "package fixture.feature\n\nclass Unrelated {\n" +
            "    fun text(): String = \"UserViewModel(val id: String) : Parent()\"\n}"
        project.write("feature/src/main/kotlin/Unrelated.kt", unrelated)
        caller("error(\"\")", "")
        project.compile()
        assertEquals(mapOf("UserViewModel" to listOf("id")), passed(GENERATED))

        project.write("feature/src/main/kotlin/Unrelated.kt", unrelated.replace("String) :", "Int) :"))
        val result = project.compile()
        assertEquals(TaskOutcome.UP_TO_DATE, result.task(":feature:generateMainIocViewModels")?.outcome)

        project.write(
            "feature/src/main/kotlin/OtherViewModel.kt",
            "package fixture.feature\n\nclass OtherViewModel(val page: Int) : Parent()"
        )
        assertEqualToClean(mapOf("OtherViewModel" to listOf("page"), "UserViewModel" to listOf("id")))

        File(root, "feature/src/main/kotlin/OtherViewModel.kt")
            .renameTo(File(root, "feature/src/main/kotlin/Renamed.kt"))
        assertEqualToClean(mapOf("OtherViewModel" to listOf("page"), "UserViewModel" to listOf("id")))

        project.delete("feature/src/main/kotlin/Renamed.kt")
        assertEqualToClean(mapOf("UserViewModel" to listOf("id")))

        project.write("api/src/main/kotlin/Key.kt", "package fixture.api\n\nclass Key(val value: String)")
        assertEqualToClean(emptyMap())

        project.write("api/src/main/kotlin/Key.kt", "package fixture.api\n\ndata class Key(val value: String)")
        project.write("data/src/main/kotlin/Middle.kt", "package fixture.data\n\nabstract class Middle")
        assertEqualToClean(emptyMap())
    }

    private fun assertEqualToClean(expected: Map<String, List<String>>) {
        project.compile()
        val clean = folder.newFolder()
        project.copy(clean).compile()

        assertEquals(expected, passed(GENERATED))
        assertEquals(contents(File(clean, GENERATED)), contents(File(root, GENERATED)))
    }

    private fun contents(directory: File): Map<String, String> {
        return directory.listFiles().orEmpty().associate { it.name to it.readText() }
    }

    private fun screen(call: String) {
        project.write(
            "feature/src/main/kotlin/Panel.kt",
            "package fixture.feature\n\nimport androidx.compose.runtime.Composable\n\n" +
                "@Composable\nfun Panel(model: UserViewModel = $call) {\n}"
        )
    }

    private fun orders(filter: String) {
        val models = File(root, "api/src/main/kotlin/Models.kt")
        models.writeText(models.readText().replace(Regex("(data )?class Filter.*"), filter))
        project.write(
            "feature/src/main/kotlin/UserViewModel.kt",
            """
            package fixture.feature

            import fixture.api.Filter
            import fixture.api.Number
            import fixture.api.Tab
            import fixture.data.BaseViewModel

            class UserViewModel(val tab: Tab, val filter: Filter, val number: Number) : BaseViewModel()
            """
        )
    }

    private fun jvmModule(name: String, dependencies: String) {
        project.write(
            "$name/build.gradle.kts",
            """
            plugins {
                `java-library`
                id("org.jetbrains.kotlin.jvm")
                id("com.ioc.di")
            }

            dependencies {
                $dependencies
            }
            """
        )
    }

    private fun model(parameters: String) {
        project.write(
            "feature/src/main/kotlin/UserViewModel.kt",
            "package fixture.feature\n\n" +
                "import androidx.lifecycle.ViewModel\n" +
                "import fixture.api.UserId\n\n" +
                "class UserViewModel(\n    $parameters\n) : ViewModel()"
        )
    }

    private fun caller(call: String, imports: String = "import fixture.feature.injectUserViewModel") {
        project.write(
            "app/src/main/kotlin/Body.kt",
            "package fixture.app\n\n" +
                "import androidx.compose.runtime.Composable\n" +
                "import fixture.api.UserId\n" +
                "import fixture.feature.UserViewModel\n" +
                "$imports\n\n" +
                "@Composable\nfun Body(model: UserViewModel = $call) {\n}"
        )
    }

    private fun passed(directory: String): Map<String, List<String>> {
        return File(root, directory).listFiles().orEmpty().associate { file ->
            val model = file.name.removePrefix("fixture.feature.").removeSuffix("Injections.kt")
            val line = file.readLines().single { it.startsWith("@com.ioc.PassedArguments") }
            return@associate model to Regex("\"(\\w+)\"").findAll(line).map { it.groupValues[1] }.toList()
        }.toSortedMap()
    }

    private fun generated(): List<File> {
        return File(root, GENERATED).listFiles().orEmpty().toList()
    }

    private fun step(vararg report: String) {
        project.assertIncrementalBuild(report.toList(), folder.newFolder())
    }

    private fun composeModule(name: String, dependencies: String, extra: String = "") {
        val version = System.getProperty("composeVersion")
        project.write(
            "$name/build.gradle.kts",
            """
            plugins {
                `java-library`
                id("org.jetbrains.kotlin.jvm")
                id("org.jetbrains.kotlin.plugin.compose")
                id("com.ioc.di")
            }

            dependencies {
                implementation("androidx.compose.runtime:runtime:$version")
                $dependencies
            }

            $extra
            """
        )
    }
}
