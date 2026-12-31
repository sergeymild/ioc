package com.ioc.gradle

import org.gradle.api.DefaultTask
import org.gradle.api.Project
import org.gradle.api.artifacts.ArtifactView
import org.gradle.api.artifacts.Configuration
import org.gradle.api.artifacts.component.ComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.transform.CacheableTransform
import org.gradle.api.artifacts.transform.InputArtifact
import org.gradle.api.artifacts.transform.TransformAction
import org.gradle.api.artifacts.transform.TransformOutputs
import org.gradle.api.artifacts.transform.TransformParameters
import org.gradle.api.attributes.Attribute
import org.gradle.api.attributes.Usage
import org.gradle.api.component.AdhocComponentWithVariants
import org.gradle.api.distribution.DistributionContainer
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileCollection
import org.gradle.api.file.FileTree
import org.gradle.api.file.FileSystemLocation
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.plugins.ExtensionAware
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Sync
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
import org.gradle.api.tasks.TaskProvider
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilation
import org.jetbrains.kotlin.gradle.plugin.KotlinCompilerPluginSupportPlugin
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType
import org.jetbrains.kotlin.gradle.plugin.KotlinSourceSet
import org.jetbrains.kotlin.gradle.plugin.KotlinSourceSetContainer
import org.jetbrains.kotlin.gradle.plugin.SubpluginArtifact
import org.jetbrains.kotlin.gradle.plugin.SubpluginOption
import org.jetbrains.kotlin.gradle.plugin.getKotlinPluginVersion
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.TestExecutable
import org.jetbrains.kotlin.gradle.swiftexport.ExperimentalSwiftExportDsl
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.swiftexport.SwiftExportExtension
import org.jetbrains.kotlin.gradle.tasks.KotlinCompileTool
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask
import org.jetbrains.kotlin.gradle.targets.jvm.KotlinJvmTarget
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.util.zip.ZipFile

private const val GROUP = "com.ioc"
private val VERSION = DiGradlePlugin::class.java.`package`.implementationVersion
private const val COMPOSE = "org.jetbrains.kotlin.plugin.compose"
private const val JVM = "org.jetbrains.kotlin.jvm"
private const val MULTIPLATFORM = "org.jetbrains.kotlin.multiplatform"
private const val SWIFT_EXPORT = "SwiftExport"
private const val COMPOSE_DESKTOP_TASK = "createDistributable"
private const val BEFORE_COMPOSE = "-Xcompiler-plugin-order=com.ioc.di>androidx.compose.compiler.plugins.kotlin"
private const val ARTIFACT_TYPE = "artifactType"
private const val ANDROID_CLASSES = "android-classes-jar"
private const val ANDROID_ABI = "ioc-abi-android"
private const val JVM_ABI = "ioc-abi-jvm"
private const val SOURCES = "ioc-sources"
private const val JAVA_API = "apiElements"
private val JVM_CLASSES = listOf("jar", "java-classes-directory", "directory")

interface DiExtension {
    val graph: Property<Boolean>
}

@CacheableTransform
abstract class HashAbi : TransformAction<TransformParameters.None> {
    @get:InputArtifact
    @get:CompileClasspath
    abstract val artifact: Provider<FileSystemLocation>

    override fun transform(outputs: TransformOutputs) {
        outputs.file("classes.txt").writeText(classLines(artifact.get().asFile).joinToString("\n"))
    }
}

@CacheableTask
abstract class HashClasses : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val artifacts: ConfigurableFileCollection

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val others: ConfigurableFileCollection

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val sources: ConfigurableFileCollection

    @get:OutputFile
    abstract val output: RegularFileProperty

    @TaskAction
    fun generate() {
        val lines = artifacts.files.flatMap { it.readLines() } + others.files.flatMap { classLines(it) }
        val named = sources.asFileTree.files.flatMap { sourceNames(it.readText()).toList() }.toSet()
        val hashes = reachable(lines.map { ClassRecord.parse(it) }, named).map { "${it.name} ${it.hash}" }
        output.get().asFile.writeText(hash(hashes.sorted().joinToString("\n").byteInputStream()))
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

private fun classLines(entry: File): List<String> {
    val lines = mutableListOf<String>()
    if (entry.isFile) {
        ZipFile(entry).use { zip ->
            zip.entries().asSequence()
                .filter { it.name.endsWith(".class") }
                .forEach { addClassLine(zip.getInputStream(it), lines) }
        }
    } else {
        entry.walk()
            .filter { it.extension == "class" }
            .forEach { addClassLine(it.inputStream(), lines) }
    }
    return lines
}

private fun addClassLine(input: InputStream, lines: MutableList<String>) {
    val record = input.use { classRecord(it.readBytes()) } ?: return
    lines.add(record.line())
}

internal fun hash(input: InputStream): String {
    val digest = MessageDigest.getInstance("SHA-256")
    input.use { it.copyTo(DigestOutputStream(OutputStream.nullOutputStream(), digest)) }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

class DiGradlePlugin : KotlinCompilerPluginSupportPlugin {
    private val variantSources = mutableMapOf<String, ConfigurableFileCollection>()
    private val compilations = mutableListOf<KotlinCompilation<*>>()

    override fun apply(target: Project) {
        for (id in listOf("com.android.application", "com.android.library")) {
            target.pluginManager.withPlugin(id) {
                collectVariantSources(target) { name -> variantSources(target, name) }
                val publish = { configuration: String, sources: Provider<List<Any>>, before: String ->
                    publishSources(target, configuration, sources, listOf(before))
                }
                addVariantFunctions(target, publish) { name, sources, visible, classpath, before ->
                    val plugins = target.plugins
                    if (!plugins.hasPlugin(COMPOSE) || plugins.hasPlugin(MULTIPLATFORM)) {
                        return@addVariantFunctions null
                    }
                    val shared = target.provider { return@provider projectSources(classpath) }
                    return@addVariantFunctions viewModelFunctions(target, name, sources, listOf(visible, shared), before)
                }
            }
        }
        for (id in listOf(JVM, MULTIPLATFORM)) {
            target.pluginManager.withPlugin(id) {
                target.pluginManager.withPlugin(COMPOSE) {
                    addSourceSetFunctions(target)
                }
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
        for (type in JVM_CLASSES) {
            registerHash(target, type, JVM_ABI)
        }
        registerHash(target, ANDROID_CLASSES, ANDROID_ABI)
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
        val android = kotlinCompilation.platformType == KotlinPlatformType.androidJvm
        val classes = ANDROID_CLASSES.takeIf { android }
        val isHidden = hiddenFrom(compile)
        val sources = sources(project, kotlinCompilation)
        val compiled = project.files(
            sources,
            project.provider {
                return@provider kotlinCompilation.associatedCompilations.map { main -> sources(project, main) }
            }
        )
        compilations.add(kotlinCompilation)
        if (kotlinCompilation.name == "main" && (multiplatform || !android)) {
            val directories = project.provider<List<Any>> {
                return@provider kotlinCompilation.allKotlinSourceSets.flatMap { written(project, it) }
            }
            publishSources(project, kotlinCompilation.target.apiElementsConfigurationName, directories)
        }
        val hidden = runtime?.let { classpath(project, it, classes, isHidden) } ?: project.files()
        val classesHash = project.tasks.register("hash${name}IocClasses", HashClasses::class.java) {
            if (!native) {
                val abi = if (android) ANDROID_ABI else JVM_ABI
                it.artifacts.from(classpath(project, compile, abi) { true })
                runtime?.let { running -> it.artifacts.from(classpath(project, running, abi, isHidden)) }
                if (!android) {
                    it.others.from(untransformed(compile) { true })
                    runtime?.let { running -> it.others.from(untransformed(running, isHidden)) }
                }
                it.sources.from(compiled)
            }
            it.output.set(project.layout.buildDirectory.file("ioc-classes/$directory.txt"))
        }
        val anchor = project.tasks.register("generate${name}IocGraph", GenerateGraphAnchor::class.java) {
            it.sources.from(compiled)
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

    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    private fun addSourceSetFunctions(project: Project) {
        val kotlin = project.extensions.getByType(KotlinSourceSetContainer::class.java)
        kotlin.sourceSets.all { sourceSet ->
            val sources = project.provider { return@provider written(project, sourceSet) }
            val visible = project.provider {
                return@provider visibleFrom(sourceSet).flatMap { written(project, it) }
            }
            val shared = project.provider {
                val compilation = compilations.filter { sourceSet in it.allKotlinSourceSets }
                    .minByOrNull { "${it.target.name}/${it.name}" }
                    ?: return@provider project.files()
                val classpath = project.configurations.getByName(compilation.compileDependencyConfigurationName)
                return@provider projectSources(classpath)
            }
            val task = viewModelFunctions(project, sourceSet.name, sources, listOf(visible, shared))
            task.configure {
                it.output.set(project.layout.buildDirectory.dir("generated/ioc-view-models/${sourceSet.name}"))
            }
            sourceSet.generatedKotlin.srcDir(task.flatMap { it.output })
        }
    }

    private fun written(project: Project, sourceSet: KotlinSourceSet): List<FileTree> {
        val build = project.layout.buildDirectory.get().asFile
        val set = sourceSet.kotlin
        return set.srcDirs.filterNot { it.startsWith(build) }.map { directory ->
            val tree = project.fileTree(directory) {
                it.include(set.includes)
                it.exclude(set.excludes + set.filter.excludes)
            }
            return@map tree.builtBy(set)
        }
    }

    private fun visibleFrom(sourceSet: KotlinSourceSet): Set<KotlinSourceSet> {
        val associated = compilations.filter { sourceSet in it.allKotlinSourceSets }
            .map { compilation -> compilation.associatedCompilations.flatMap { it.allKotlinSourceSets }.toSet() }
            .reduceOrNull { first, second -> first intersect second }
            .orEmpty()
        return below(sourceSet) + associated
    }

    private fun below(sourceSet: KotlinSourceSet): Set<KotlinSourceSet> {
        return sourceSet.dependsOn.flatMap { below(it) + it }.toSet()
    }

    private fun viewModelFunctions(
        project: Project,
        name: String,
        sources: Any,
        visible: Any,
        before: List<String> = emptyList()
    ): TaskProvider<GenerateViewModelFunctions> {
        val title = name.replaceFirstChar { it.uppercase() }
        val compiler = "org.jetbrains.kotlin:kotlin-compiler-embeddable:${project.getKotlinPluginVersion()}"
        val parser = project.configurations.detachedConfiguration(project.dependencies.create(compiler))
        parser.attributes {
            it.attribute(Usage.USAGE_ATTRIBUTE, project.objects.named(Usage::class.java, Usage.JAVA_RUNTIME))
        }
        val select = project.tasks.register("select${title}IocSources", SelectViewModelSources::class.java) {
            it.sources.from(sources)
            it.visible.from(visible)
            val selected = project.layout.buildDirectory.dir("ioc-selected/$name")
            it.selectedSources.set(selected.map { directory -> directory.dir("sources") })
            it.selectedVisible.set(selected.map { directory -> directory.dir("visible") })
            it.dependsOn(before)
        }
        return project.tasks.register("generate${title}IocViewModels", GenerateViewModelFunctions::class.java) {
            it.sources.from(select.flatMap { task -> task.selectedSources })
            it.visible.from(select.flatMap { task -> task.selectedVisible })
            it.parser.from(parser)
        }
    }

    private fun publishSources(
        project: Project,
        configuration: String,
        sources: Provider<List<Any>>,
        before: List<String> = emptyList()
    ) {
        project.configurations.matching { it.name == configuration }.all { published ->
            val title = configuration.replaceFirstChar { it.uppercase() }
            val output = project.layout.buildDirectory.dir("ioc-sources/$configuration")
            val collect = project.tasks.register("collect${title}IocSources", Sync::class.java) { task ->
                sources.get().forEachIndexed { index, directory ->
                    task.from(directory) { it.into(index.toString()) }
                }
                task.include("**/*.kt")
                task.dependsOn(before)
                task.into(output)
            }
            val variant = published.outgoing.variants.maybeCreate("iocSources")
            if (configuration == JAVA_API) {
                val java = project.components.getByName("java") as AdhocComponentWithVariants
                java.withVariantsFromConfiguration(published) {
                    if (it.configurationVariant.name == variant.name) {
                        it.skip()
                    }
                }
            }
            variant.attributes.attribute(Attribute.of(SOURCES, String::class.java), SOURCES)
            variant.artifact(output) {
                it.type = SOURCES
                it.builtBy(collect)
            }
        }
    }

    private fun projectSources(classpath: Configuration): FileCollection {
        return classpath.incoming.artifactView { view ->
            view.isLenient = true
            view.componentFilter { it is ProjectComponentIdentifier }
            view.attributes { it.attribute(Attribute.of(ARTIFACT_TYPE, String::class.java), SOURCES) }
        }.files
    }

    private fun registerHash(project: Project, from: String, to: String) {
        project.dependencies.registerTransform(HashAbi::class.java) {
            it.from.attribute(Attribute.of(ARTIFACT_TYPE, String::class.java), from)
            it.to.attribute(Attribute.of(ARTIFACT_TYPE, String::class.java), to)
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

    private fun hiddenFrom(compile: Provider<Configuration>): (ComponentIdentifier) -> Boolean {
        val visible = lazy {
            return@lazy compile.get().incoming.resolutionResult.allComponents.map { it.id }.toSet()
        }
        return { it !in visible.value }
    }

    private fun classpath(
        project: Project,
        configuration: Provider<Configuration>,
        type: String?,
        include: (ComponentIdentifier) -> Boolean
    ): FileCollection {
        return project.files(
            project.provider { return@provider view(configuration.get(), type, include).files }
        )
    }

    private fun untransformed(
        configuration: Provider<Configuration>,
        include: (ComponentIdentifier) -> Boolean
    ): Provider<List<File>> {
        val resolved = configuration.flatMap { view(it, null, include).artifacts.resolvedArtifacts }
        return resolved.map { artifacts ->
            val type = Attribute.of(ARTIFACT_TYPE, String::class.java)
            return@map artifacts
                .filter { it.variant.attributes.getAttribute(type) !in JVM_CLASSES }
                .map { it.file }
        }
    }

    private fun view(
        configuration: Configuration,
        type: String?,
        include: (ComponentIdentifier) -> Boolean
    ): ArtifactView {
        return configuration.incoming.artifactView { view ->
            view.componentFilter {
                return@componentFilter include(it)
            }
            if (type != null) {
                view.attributes {
                    it.attribute(Attribute.of(ARTIFACT_TYPE, String::class.java), type)
                }
            }
        }
    }
}
