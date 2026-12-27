package com.ioc.gradle

import org.gradle.api.DefaultTask
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.component.ComponentIdentifier
import org.gradle.api.attributes.Attribute
import org.gradle.api.distribution.DistributionContainer
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.plugins.ExtensionAware
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.CompileClasspath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilerPluginSupportPlugin
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.plugin.KotlinSourceSetContainer
import org.jetbrains.kotlin.gradle.plugin.SubpluginArtifact
import org.jetbrains.kotlin.gradle.plugin.SubpluginOption
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.TestExecutable
import org.jetbrains.kotlin.gradle.swiftexport.ExperimentalSwiftExportDsl
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.swiftexport.SwiftExportExtension
import org.jetbrains.kotlin.gradle.tasks.KotlinCompileTool
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask
import org.jetbrains.kotlin.gradle.targets.jvm.KotlinJvmTarget
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.util.zip.ZipFile

private const val GROUP = "com.ioc"
private val VERSION = DiGradlePlugin::class.java.`package`.implementationVersion
private const val COMPOSE = "org.jetbrains.kotlin.plugin.compose"
private const val MULTIPLATFORM = "org.jetbrains.kotlin.multiplatform"
private const val SWIFT_EXPORT = "SwiftExport"
private const val COMPOSE_DESKTOP_TASK = "createDistributable"
private const val BEFORE_COMPOSE = "-Xcompiler-plugin-order=com.ioc.di>androidx.compose.compiler.plugins.kotlin"

interface DiExtension {
    val graph: Property<Boolean>
}

@CacheableTask
abstract class HashClasses : DefaultTask() {
    @get:CompileClasspath
    abstract val classpath: ConfigurableFileCollection

    @get:OutputFile
    abstract val output: RegularFileProperty

    @TaskAction
    fun generate() {
        val hashes = mutableListOf<String>()
        for (entry in classpath.files) {
            if (entry.isFile) {
                ZipFile(entry).use { zip ->
                    zip.entries().asSequence()
                        .filter { it.name.endsWith(".class") }
                        .forEach { addClass(zip.getInputStream(it), hashes) }
                }
            } else {
                entry.walk()
                    .filter { it.extension == "class" }
                    .forEach { addClass(it.inputStream(), hashes) }
            }
        }
        output.get().asFile.writeText(hash(hashes.sorted().joinToString("\n").byteInputStream()))
    }

    private fun addClass(input: InputStream, hashes: MutableList<String>) {
        val bytes = input.use { abi(it) } ?: return
        hashes.add(hash(bytes.inputStream()))
    }
}

@CacheableTask
abstract class GenerateGraphAnchor : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val testSources: ConfigurableFileCollection

    @get:Input
    abstract val test: Property<Boolean>

    @get:Input
    abstract val native: Property<Boolean>

    @get:Input
    abstract val fileName: Property<String>

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val classesHash: RegularFileProperty

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun generate() {
        output.get().asFile.listFiles()?.forEach { it.delete() }
        if (test.get() && testSources.asFileTree.isEmpty) {
            return
        }
        val inputs = sourceHashes().sorted() + classesHash.get().asFile.readText()
        val hash = hash(inputs.joinToString("\n").byteInputStream())
        val visibility = if (native.get()) "private " else ""
        val declaration = "${visibility}class Graph"
        val content = "package com.ioc.generated\n\n$declaration\n\nprivate const val INPUTS = \"$hash\"\n"
        output.file(fileName).get().asFile.writeText(content)
    }

    private fun sourceHashes(): List<String> {
        val hashes = mutableListOf<String>()
        sources.asFileTree.visit {
            if (!it.isDirectory) {
                hashes.add("${it.relativePath}:${hash(it.open())}")
            }
        }
        return hashes
    }
}

private fun hash(input: InputStream): String {
    val digest = MessageDigest.getInstance("SHA-256")
    input.use { it.copyTo(DigestOutputStream(OutputStream.nullOutputStream(), digest)) }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

class DiGradlePlugin : KotlinCompilerPluginSupportPlugin {
    private val variantSources = mutableMapOf<String, ConfigurableFileCollection>()

    override fun apply(target: Project) {
        for (id in listOf("com.android.application", "com.android.library")) {
            target.pluginManager.withPlugin(id) {
                collectVariantSources(target) { name -> variantSources(target, name) }
            }
        }
        target.pluginManager.withPlugin(MULTIPLATFORM) {
            val kotlin = target.extensions.getByType(KotlinSourceSetContainer::class.java)
            kotlin.sourceSets.named("commonMain") { sourceSet ->
                sourceSet.dependencies {
                    implementation("$GROUP:runtime:$VERSION")
                }
            }
            target.pluginManager.withPlugin(COMPOSE) {
                kotlin.sourceSets.named("commonMain") { sourceSet ->
                    sourceSet.dependencies {
                        implementation("$GROUP:runtime-compose:$VERSION")
                    }
                }
            }
        }
        target.extensions.create("ioc", DiExtension::class.java)
    }

    override fun isApplicable(kotlinCompilation: KotlinCompilation<*>): Boolean {
        return when (kotlinCompilation.platformType) {
            KotlinPlatformType.jvm, KotlinPlatformType.androidJvm, KotlinPlatformType.native -> true
            else -> false
        }
    }

    override fun getCompilerPluginId(): String {
        return "com.ioc.di"
    }

    override fun getPluginArtifact(): SubpluginArtifact {
        return SubpluginArtifact(GROUP, "compiler-plugin", VERSION)
    }

    override fun applyToCompilation(
        kotlinCompilation: KotlinCompilation<*>
    ): Provider<List<SubpluginOption>> {
        val project = kotlinCompilation.target.project
        val extension = project.extensions.getByType(DiExtension::class.java)
        val fixtures = kotlinCompilation.name.endsWith("testFixtures", ignoreCase = true)
        val test = fixtures || kotlinCompilation.name.endsWith("test", ignoreCase = true)
        val appAndroidTest = kotlinCompilation.name.endsWith("AndroidTest") &&
            project.plugins.hasPlugin("com.android.application")
        val program = project.provider {
            return@provider buildsProgram(kotlinCompilation)
        }
        val multiplatform = project.plugins.hasPlugin(MULTIPLATFORM)
        val sharedAndroid = multiplatform && kotlinCompilation.platformType == KotlinPlatformType.androidJvm
        val switch = if (sharedAndroid) program else extension.graph.orElse(program)
        val native = kotlinCompilation.platformType == KotlinPlatformType.native
        val graph = switch.map {
            return@map if (test) !appAndroidTest && !fixtures else it && (!native || buildsProgram(kotlinCompilation))
        }
        val target = kotlinCompilation.target.name.takeIf { multiplatform }
        val path = listOfNotNull(target, kotlinCompilation.name)
        val name = path.joinToString("") { part -> part.replaceFirstChar { it.uppercase() } }
        val directory = path.joinToString("/")
        val compile = project.configurations.named(kotlinCompilation.compileDependencyConfigurationName)
        val runtime = kotlinCompilation.runtimeDependencyConfigurationName?.let { project.configurations.named(it) }
        val hidden = runtime?.let { hiddenClasspath(project, kotlinCompilation, compile, it) } ?: project.files()
        val classesHash = project.tasks.register("hash${name}IocClasses", HashClasses::class.java) {
            it.classpath.from(project.provider {
                return@provider classes(compile.get(), kotlinCompilation) { true }
            }, hidden)
            it.output.set(project.layout.buildDirectory.file("ioc-classes/$directory.txt"))
        }
        val anchor = project.tasks.register("generate${name}IocGraph", GenerateGraphAnchor::class.java) {
            val sources = sources(project, kotlinCompilation)
            it.sources.from(
                sources,
                project.provider {
                    return@provider kotlinCompilation.associatedCompilations.map { main -> sources(project, main) }
                }
            )
            it.testSources.from(sources)
            it.test.set(test)
            it.native.set(native)
            it.fileName.set(project.provider { return@provider anchorName(project, directory, native) })
            it.classesHash.set(classesHash.flatMap { task -> task.output })
            it.output.set(project.layout.buildDirectory.dir("generated/ioc/$directory"))
        }
        val report = project.layout.buildDirectory.dir("ioc/$directory")
        kotlinCompilation.defaultSourceSet.dependencies {
            implementation("$GROUP:runtime:$VERSION")
        }
        project.pluginManager.withPlugin(COMPOSE) {
            kotlinCompilation.defaultSourceSet.dependencies {
                implementation("$GROUP:runtime-compose:$VERSION")
            }
        }
        kotlinCompilation.compileTaskProvider.configure { task ->
            if (task is KotlinCompilationTask<*> && project.plugins.hasPlugin(COMPOSE)) {
                task.compilerOptions.freeCompilerArgs.add(BEFORE_COMPOSE)
            }
            val tool = task as KotlinCompileTool
            tool.source(filesIf(project, graph, anchor.flatMap { task -> task.output }))
            tool.libraries.from(filesIf(project, graph, hidden))
            task.outputs.dirs(filesIf(project, graph, report))
            val label = "ioc ${project.path} $directory"
            task.doLast(LogGraph(label, report.get().asFile, project.rootDir, graph))
        }
        runtime?.let { running ->
            compile.configure { compiled ->
                compiled.incoming.beforeResolve {
                    if (graph.get()) {
                        compiled.shouldResolveConsistentlyWith(running.get())
                    }
                }
            }
        }
        return graph.map {
            val options = listOf(
                SubpluginOption("test", test.toString()),
                SubpluginOption("project", projectId(project)),
                SubpluginOption("multiplatform", multiplatform.toString())
            )
            return@map if (it) {
                options + SubpluginOption("report", report.get().file("index.txt").asFile.path)
            } else {
                options
            }
        }
    }

    private fun filesIf(project: Project, condition: Provider<Boolean>, files: Any): FileCollection {
        return project.files(project.provider { return@provider if (condition.get()) files else emptyList<Any>() })
    }

    private fun projectId(project: Project): String {
        return "${project.group}/${project.rootProject.name}${project.buildTreePath}"
    }

    private fun anchorName(project: Project, directory: String, native: Boolean): String {
        if (!native) {
            return "IocGraph.kt"
        }
        val path = "${projectId(project)}/$directory"
        return "IocGraph_${hash(path.byteInputStream()).take(8)}.kt"
    }

    private fun buildsProgram(compilation: KotlinCompilation<*>): Boolean {
        val target = compilation.target
        if (target is KotlinNativeTarget) {
            val exports = namesSwiftModule(target.project)
            return target.binaries.any { it !is TestExecutable && (exports || !it.name.startsWith(SWIFT_EXPORT)) }
        }
        if (target is KotlinJvmTarget) {
            val distributions = target.project.extensions.findByType(DistributionContainer::class.java)
            if (target.name in distributions?.names.orEmpty()) {
                return true
            }
        }
        if (compilation.platformType == KotlinPlatformType.jvm && COMPOSE_DESKTOP_TASK in target.project.tasks.names) {
            return true
        }
        val plugins = target.project.plugins
        return plugins.hasPlugin("com.android.application") || plugins.hasPlugin("application")
    }

    @OptIn(ExperimentalSwiftExportDsl::class)
    private fun namesSwiftModule(project: Project): Boolean {
        val kotlin = project.extensions.getByName("kotlin") as ExtensionAware
        val swift = kotlin.extensions.findByType(SwiftExportExtension::class.java) ?: return false
        return swift.moduleName.isPresent || swift.flattenPackage.isPresent
    }

    private fun variantSources(project: Project, name: String): ConfigurableFileCollection {
        return variantSources.getOrPut(name) { project.objects.fileCollection() }
    }

    private fun sources(project: Project, compilation: KotlinCompilation<*>): FileCollection {
        val sourceSets = project.provider {
            return@provider compilation.allKotlinSourceSets.map { it.kotlin }
        }
        return project.files(sourceSets, variantSources(project, compilation.name))
    }

    private fun hiddenClasspath(
        project: Project,
        compilation: KotlinCompilation<*>,
        compile: Provider<Configuration>,
        runtime: Provider<Configuration>
    ): FileCollection {
        val visible = lazy {
            return@lazy compile.get().incoming.resolutionResult.allComponents.map { it.id }.toSet()
        }
        return project.files(
            project.provider {
                return@provider classes(runtime.get(), compilation) {
                    return@classes it !in visible.value
                }
            }
        )
    }

    private fun classes(
        configuration: Configuration,
        compilation: KotlinCompilation<*>,
        include: (ComponentIdentifier) -> Boolean
    ): FileCollection {
        return configuration.incoming.artifactView { view ->
            view.componentFilter {
                return@componentFilter include(it)
            }
            if (compilation.platformType == KotlinPlatformType.androidJvm) {
                view.attributes {
                    it.attribute(
                        Attribute.of("artifactType", String::class.java),
                        "android-classes-jar"
                    )
                }
            }
        }.files
    }
}
