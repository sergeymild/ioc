package com.ioc.gradle

import org.gradle.testkit.runner.BuildResult
import org.gradle.testkit.runner.GradleRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AndroidAnchorTest {
    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var root: File
    private lateinit var project: Fixture

    @Before
    fun setUp() {
        root = folder.newFolder("android")
        project = Fixture(root)
        val repo = System.getProperty("repo")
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
            rootProject.name = "android"
            """
        )
        project.write("gradle.properties", "org.gradle.configuration-cache=true\norg.gradle.vfs.watch=false")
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
                    classpath("com.android.tools.build:gradle:${System.getProperty("agpVersion")}")
                    classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:${System.getProperty("kotlinVersion")}")
                    classpath("org.jetbrains.kotlin:compose-compiler-gradle-plugin:${System.getProperty("kotlinVersion")}")
                    classpath("com.ioc:gradle-plugin:$VERSION")
                }
            }

            apply(plugin = "com.android.library")
            apply(plugin = "com.ioc.di")

            abstract class Generate : DefaultTask() {
                @get:InputFile
                abstract val input: RegularFileProperty

                @get:OutputDirectory
                abstract val output: DirectoryProperty

                @TaskAction
                fun generate() {
                    input.get().asFile.copyTo(output.file("Generated.java").get().asFile, true)
                }
            }

            val generate = tasks.register<Generate>("generateJava") {
                input.set(file("template.txt"))
            }

            configure<com.android.build.api.dsl.LibraryExtension> {
                namespace = "fixture.android"
                compileSdk = 37
                sourceSets.getByName("main").kotlin.directories.add("extra")
                sourceSets.getByName("test").kotlin.directories.add("checks")
            }

            configure<com.android.build.api.variant.LibraryAndroidComponentsExtension> {
                onVariants(selector().withName("debug")) {
                    it.sources.java!!.addGeneratedSourceDirectory(generate, Generate::output)
                }
            }
            """
        )
        project.write("template.txt", "class Generated {}")
        project.write("src/main/java/Legacy.java", "class Legacy {}")
        project.write("extra/Extra.kt", "class Extra")
    }

    @Test
    fun `follows java, custom and generated sources`() {
        val initial = anchor("debug")

        project.write("src/main/java/Legacy.java", "class Legacy { int id; }")
        val java = anchor("debug")
        project.write("extra/Extra.kt", "class Extra(val id: Int)")
        val custom = anchor("debug")
        project.write("template.txt", "class Generated { int id; }")
        val generated = anchor("debug")

        assertNotEquals(initial, java)
        assertNotEquals(java, custom)
        assertNotEquals(custom, generated)
    }

    @Test
    fun `takes unit test sources from the variant`() {
        run("debugUnitTest")
        assertFalse(file("debugUnitTest").exists())
        val main = anchor("debug")

        project.write("checks/Check.kt", "class Check")
        val initial = anchor("debugUnitTest")
        project.write("checks/Check.kt", "class Check(val id: Int)")

        assertNotEquals(initial, anchor("debugUnitTest"))
        assertEquals(main, anchor("debug"))

        val changed = anchor("debugUnitTest")
        project.write("src/main/java/Legacy.java", "class Legacy { int id; }")

        assertNotEquals(changed, anchor("debugUnitTest"))
    }

    @Test
    fun `gives library android tests a test graph`() {
        gradle("compileDebugAndroidTestKotlin")
        androidTest()

        gradle("compileDebugAndroidTestKotlin")

        assertTrue(
            File(root, "build/ioc/debugAndroidTest/index.txt").readLines()
                .contains("Check.database -> Database (fixture.android)")
        )
    }

    @Test
    fun `does not give app android tests a graph of their own`() {
        application()
        project.write("src/main/AndroidManifest.xml", "<manifest />")
        androidTest()

        gradle("compileDebugAndroidTestKotlin")

        assertFalse(File(root, "build/ioc/debugAndroidTest/index.txt").exists())
        assertFalse(file("debugAndroidTest").exists())
    }

    @Test
    fun `lets an app android test inject a view model`() {
        application("compileSdk = 37; defaultConfig.minSdk = 24")
        project.write("src/main/AndroidManifest.xml", "<manifest />")
        lifecycle(System.getProperty("lifecycleVersion"))
        project.write(
            "src/androidTest/kotlin/ProfileTest.kt",
            """
            package fixture.android

            import androidx.lifecycle.ViewModel
            import com.ioc.Inject

            class Model : ViewModel()

            class ProfileTest {
                @Inject
                lateinit var model: Model
            }
            """
        )

        gradle("compileDebugAndroidTestKotlin")
    }

    @Test
    fun `raises an old lifecycle to the version the runtime needs`() {
        lifecycle("2.7.0")

        val dependencies = gradle("dependencies").output

        assertTrue(dependencies, dependencies.contains("androidx.lifecycle:lifecycle-viewmodel:2.7.0 -> 2.8.0"))
    }

    @Test
    fun `adds no lifecycle to a project without it`() {
        val dependencies = gradle("dependencies").output

        assertTrue(dependencies, dependencies.contains("com.ioc:runtime:$VERSION"))
        assertFalse(dependencies, dependencies.contains("androidx.lifecycle"))
    }

    @Test
    fun `takes providers of a library from the sources of the variant`() {
        address("debug")
        address("release")
        project.write(
            "src/main/kotlin/Screen.kt",
            """
            package fixture.android

            import com.ioc.Inject
            import com.ioc.Qualifier

            @Qualifier
            annotation class Url

            class Screen {
                @Inject
                @Url
                lateinit var url: String
            }
            """
        )
        File(root, "build.gradle.kts").appendText(
            "\nconfigure<com.ioc.gradle.DiExtension> { graph.set(true) }\n"
        )

        gradle("compileDebugKotlin")
        gradle("compileReleaseKotlin")

        for (variant in listOf("debug", "release")) {
            assertEquals(
                listOf("Screen.url -> @Url ${variant}Url (fixture.android)"),
                File(root, "build/ioc/$variant/index.txt").readLines()
            )
        }
    }

    @Test
    fun `builds each app build type from its own providers`() {
        application("compileSdk = 37; buildTypes.create(\"staging\")")
        project.write("src/main/AndroidManifest.xml", "<manifest />")
        address("debug")
        project.write(
            "src/main/kotlin/Screen.kt",
            """
            package fixture.android

            import com.ioc.Inject
            import com.ioc.Qualifier

            @Qualifier
            annotation class Url

            class Screen {
                @Inject
                @Url
                lateinit var url: String
            }
            """
        )

        gradle("compileDebugKotlin")
        val failure = runner("compileStagingKotlin").buildAndFail().output

        assertEquals(
            failure,
            listOf(
                "e: No implementation of @Url kotlin.String. Requested by Screen.url. " +
                    "Add a @Dependency @Url function or property that returns it."
            ),
            failure.lines().filter { it.startsWith("e: ") }
        )

        address("staging")
        gradle("compileStagingKotlin")

        assertEquals(
            listOf("Screen.url -> @Url stagingUrl (fixture.android)"),
            File(root, "build/ioc/staging/index.txt").readLines()
        )
    }

    @Test
    fun `builds the view model of a fragment in a hidden library`() {
        application("compileSdk = 37; defaultConfig.minSdk = 24")
        File(root, "build.gradle.kts").appendText("\ndependencies {\n    add(\"implementation\", project(\":middle\"))\n}\n")
        File(root, "settings.gradle.kts").appendText("\ninclude(\":middle\", \":screens\")\n")
        project.write("src/main/AndroidManifest.xml", "<manifest />")
        library("middle", "add(\"implementation\", project(\":screens\"))")
        library("screens", "add(\"implementation\", \"androidx.fragment:fragment:1.8.9\")")
        project.write(
            "screens/src/main/kotlin/ScreenFragment.kt",
            """
            package fixture.screens

            import androidx.fragment.app.Fragment
            import androidx.lifecycle.ViewModel
            import com.ioc.Inject

            class Model : ViewModel()

            class ScreenFragment : Fragment() {
                @Inject
                lateinit var model: Model
            }
            """
        )

        gradle("compileDebugKotlin")

        assertEquals(
            listOf("ScreenFragment.model -> Model (fixture.screens), ViewModel"),
            File(root, "build/ioc/debug/index.txt").readLines()
        )
    }

    @Test
    fun `tells apart two libraries with the same module name`() {
        application("compileSdk = 37; defaultConfig.minSdk = 24")
        File(root, "build.gradle.kts").appendText(
            "\ndependencies {\n" +
                "    add(\"implementation\", project(\":login:ui\"))\n" +
                "    add(\"implementation\", project(\":profile:ui\"))\n" +
                "}\n"
        )
        File(root, "settings.gradle.kts").appendText("\ninclude(\":login:ui\", \":profile:ui\")\n")
        project.write("src/main/AndroidManifest.xml", "<manifest />")
        for ((module, name) in listOf("login" to "Login", "profile" to "Profile")) {
            project.write(
                "$module/ui/build.gradle.kts",
                """
                apply(plugin = "com.android.library")
                apply(plugin = "org.jetbrains.kotlin.plugin.compose")
                apply(plugin = "com.ioc.di")

                configure<com.android.build.api.dsl.LibraryExtension> {
                    namespace = "fixture.$module"
                    compileSdk = 37
                    defaultConfig.minSdk = 24
                }

                dependencies {
                    add("implementation", "androidx.compose.runtime:runtime:${System.getProperty("composeVersion")}")
                }
                """
            )
            project.write(
                "$module/ui/src/main/kotlin/Screen.kt",
                """
                package fixture.ui

                import androidx.compose.runtime.Composable
                import com.ioc.inject

                class $name

                class ${name}Screen {
                    @Composable
                    fun Show(value: $name = inject()) {
                    }
                }
                """
            )
            project.write(
                "$module/ui/src/main/kotlin/Provider.kt",
                """
                @file:JvmName("${name}Provider")

                package fixture.ui

                import com.ioc.Dependency

                @Dependency
                fun provide(): $name {
                    return $name()
                }
                """
            )
        }

        gradle("compileDebugKotlin")
        gradle("mergeLibDexDebug")

        assertEquals(
            listOf(
                "LoginScreen.Show.value -> provide() (fixture.ui)",
                "ProfileScreen.Show.value -> provide() (fixture.ui)"
            ),
            File(root, "build/ioc/debug/index.txt").readLines()
        )
    }

    @Test
    fun `packages a published library next to a module with the same path`() {
        val minified = "buildTypes.getByName(\"debug\").isMinifyEnabled = true"
        application("compileSdk = 37; defaultConfig.minSdk = 24; $minified")
        project.write("src/main/AndroidManifest.xml", "<manifest />")
        val libs = File(root, "libs")
        publishModule(folder.newFolder("published"), libs)
        File(root, "settings.gradle.kts").appendText(
            "\ninclude(\":feature\")\ndependencyResolutionManagement.repositories.maven(url = uri(\"libs\"))\n"
        )
        File(root, "build.gradle.kts").appendText(
            "\ndependencies {\n" +
                "    add(\"implementation\", project(\":feature\"))\n" +
                "    add(\"implementation\", \"fixture:feature:1.0\")\n" +
                "}\n"
        )
        library("feature", "")
        project.write("feature/src/main/kotlin/Local.kt", "package fixture.local\n\nclass Local")

        gradle("assembleDebug")
    }

    @Test
    fun `takes the fakes of android test fixtures`() {
        application("compileSdk = 37; defaultConfig.minSdk = 24; testFixtures.enable = true")
        File(root, "gradle.properties").appendText("android.experimental.enableTestFixturesKotlinSupport=true\n")
        project.write("src/main/AndroidManifest.xml", "<manifest />")
        project.write("src/main/kotlin/Repo.kt", "package fixture.android\n\ninterface Repo\n\nclass RealRepo : Repo")
        project.write("src/main/kotlin/Url.kt", address("fixture.android", "mainUrl"))
        project.write(
            "src/main/kotlin/Screen.kt",
            """
            package fixture.android

            import com.ioc.Inject
            import com.ioc.Qualifier

            @Qualifier
            annotation class Url

            class Screen {
                @Inject
                lateinit var repo: Repo

                @Inject
                @Url
                lateinit var url: String
            }
            """
        )
        project.write(
            "src/testFixtures/kotlin/FakeRepo.kt",
            "package fixture.fake\n\nclass FakeRepo : fixture.android.Repo"
        )
        project.write("src/testFixtures/kotlin/FakeUrl.kt", address("fixture.fake", "fakeUrl"))
        project.write("src/test/kotlin/ScreenTest.kt", "package fixture.android\n\nclass ScreenTest")

        gradle("compileDebugUnitTestKotlin")

        assertEquals(
            listOf(
                "Screen.repo -> FakeRepo (fixture.fake), replaces RealRepo",
                "Screen.url -> @Url fakeUrl (fixture.fake), replaces mainUrl",
                "unused: @Url mainUrl (fixture.android)"
            ),
            File(root, "build/ioc/debugUnitTest/index.txt").readLines()
        )
    }

    @Test
    fun `generates the function for a ViewModel of an android library with data of another one`() {
        val compose = System.getProperty("composeVersion")
        File(root, "settings.gradle.kts").appendText("\ninclude(\":models\")\n")
        library("models", "")
        project.write("models/src/main/kotlin/Tab.kt", "package fixture.models\n\nenum class Tab { INFO }")
        File(root, "build.gradle.kts").appendText(
            "\napply(plugin = \"org.jetbrains.kotlin.plugin.compose\")\n" +
                "configure<com.android.build.api.dsl.LibraryExtension> { defaultConfig.minSdk = 24; testFixtures.enable = true }\n" +
                "dependencies {\n" +
                "    add(\"implementation\", project(\":models\"))\n" +
                "    add(\"implementation\", \"androidx.compose.runtime:runtime:$compose\")\n" +
                "    add(\"implementation\", " +
                "\"androidx.lifecycle:lifecycle-viewmodel:${System.getProperty("lifecycleVersion")}\")\n" +
                "}\n"
        )
        File(root, "models/build.gradle.kts").appendText(generatedBeforeBuild("models"))
        File(root, "build.gradle.kts").appendText(generatedBeforeBuild("root"))
        project.write("src/main/AndroidManifest.xml", "<manifest />")
        project.write(
            "src/main/kotlin/UserViewModel.kt",
            """
            package fixture.android

            import androidx.compose.runtime.Composable
            import androidx.lifecycle.ViewModel
            import fixture.models.Tab

            class UserViewModel(val tab: Tab) : ViewModel()

            @Composable
            fun Screen(model: UserViewModel = injectUserViewModel(Tab.INFO)) {
            }
            """
        )

        gradle("compileDebugKotlin")
        gradle("generateDebugUnitTestIocViewModels")
        gradle("generateDebugTestFixturesIocViewModels")

        val generated = File(root, "build/generated").walkTopDown()
            .single { it.name == "fixture.android.UserViewModelInjections.kt" }
        assertEquals(
            listOf("@com.ioc.PassedArguments(\"tab\")", "    tab: fixture.models.Tab,"),
            generated.readLines().filter { "PassedArguments" in it || "tab:" in it }
        )
    }

    private fun generatedBeforeBuild(name: String): String {
        return """

            abstract class Early : DefaultTask() {
                @get:OutputDirectory
                abstract val output: DirectoryProperty

                @TaskAction
                fun generate() {
                    output.file("Early.kt").get().asFile.writeText("package early.$name")
                }
            }

            val early = tasks.register<Early>("early") {
                output.set(layout.buildDirectory.dir("generated/early"))
            }

            configure<com.android.build.api.dsl.LibraryExtension> {
                sourceSets.getByName("main").kotlin.directories.add("build/generated/early")
            }

            tasks.named("preBuild") { dependsOn(early) }

            tasks.register("neverAsked") { error("neverAsked is created") }
        """.trimIndent()
    }

    private fun address(packageName: String, name: String): String {
        return "package $packageName\n\n@com.ioc.Dependency\n@fixture.android.Url\nval $name = \"$name\""
    }

    private fun publishModule(target: File, libs: File) {
        val library = Fixture(target)
        library.write("settings.gradle.kts", "rootProject.name = \"lib\"\ninclude(\":feature\")")
        library.write(
            "gradle.properties",
            "kotlin.compiler.execution.strategy=in-process\norg.gradle.jvmargs=-Xmx1g"
        )
        library.write(
            "build.gradle.kts",
            """
            buildscript {
                repositories {
                    maven(url = "${System.getProperty("repo")}")
                    google()
                    mavenCentral()
                }
                dependencies {
                    classpath("com.android.tools.build:gradle:${System.getProperty("agpVersion")}")
                    classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:${System.getProperty("kotlinVersion")}")
                    classpath("com.ioc:gradle-plugin:$VERSION")
                }
            }
            """
        )
        library.write(
            "feature/build.gradle.kts",
            """
            apply(plugin = "com.android.library")
            apply(plugin = "com.ioc.di")
            apply(plugin = "maven-publish")

            repositories {
                maven(url = "${System.getProperty("repo")}")
                google()
                mavenCentral()
            }

            configure<com.android.build.api.dsl.LibraryExtension> {
                namespace = "fixture.published"
                compileSdk = 37
                defaultConfig.minSdk = 24
                publishing.singleVariant("release")
            }

            afterEvaluate {
                configure<PublishingExtension> {
                    publications {
                        create<MavenPublication>("maven") {
                            groupId = "fixture"
                            artifactId = "feature"
                            version = "1.0"
                            from(components["release"])
                        }
                    }
                    repositories {
                        maven(url = "${libs.toURI()}")
                    }
                }
            }
            """
        )
        library.write("local.properties", "sdk.dir=${System.getenv("ANDROID_HOME")}")
        library.write("feature/src/main/kotlin/Published.kt", "package fixture.published\n\nclass Published")
        GradleRunner.create()
            .withProjectDir(target)
            .withTestKitDir(File(System.getProperty("testKit")))
            .withArguments("publish", "--quiet")
            .build()
    }

    private fun application(compileSdk: String = "compileSdk = 37") {
        val build = File(root, "build.gradle.kts")
        build.writeText(
            build.readText()
                .replace("com.android.library", "com.android.application")
                .replace("LibraryExtension", "ApplicationExtension")
                .replace("LibraryAndroidComponentsExtension", "ApplicationAndroidComponentsExtension")
                .replace("compileSdk = 37", compileSdk)
        )
    }

    private fun library(name: String, dependency: String) {
        project.write(
            "$name/build.gradle.kts",
            """
            apply(plugin = "com.android.library")
            apply(plugin = "com.ioc.di")

            configure<com.android.build.api.dsl.LibraryExtension> {
                namespace = "fixture.$name"
                compileSdk = 37
                defaultConfig.minSdk = 24
            }

            dependencies {
                $dependency
            }
            """
        )
    }

    private fun address(variant: String) {
        project.write(
            "src/$variant/kotlin/Address.kt",
            """
            package fixture.android

            import com.ioc.Dependency

            @Dependency
            @Url
            val ${variant}Url = "$variant"
            """
        )
    }

    private fun lifecycle(version: String) {
        File(root, "build.gradle.kts").appendText(
            "\ndependencies {\n    add(\"implementation\", \"androidx.lifecycle:lifecycle-viewmodel:$version\")\n}\n"
        )
    }

    private fun androidTest() {
        project.write(
            "src/androidTest/kotlin/Check.kt",
            """
            package fixture.android

            import com.ioc.Inject

            class Database

            class Check {
                @Inject
                lateinit var database: Database
            }
            """
        )
    }

    private fun anchor(variant: String): String {
        run(variant)
        return file(variant).readText()
    }

    private fun file(variant: String): File {
        return File(root, "build/generated/ioc/$variant/IocGraph.kt")
    }

    private fun run(variant: String) {
        gradle("generate${variant.replaceFirstChar { it.uppercase() }}IocGraph")
    }

    private fun gradle(task: String): BuildResult {
        return runner(task).build()
    }

    private fun runner(task: String): GradleRunner {
        return GradleRunner.create()
            .withProjectDir(root)
            .withTestKitDir(File(System.getProperty("testKit")))
            .withArguments(task, "--quiet")
    }
}
