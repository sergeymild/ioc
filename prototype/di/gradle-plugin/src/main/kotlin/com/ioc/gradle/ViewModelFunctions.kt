package com.ioc.gradle

import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import org.gradle.workers.WorkerExecutor
import java.io.File
import javax.inject.Inject

@DisableCachingByDefault(because = "Reading the sources is faster than the build cache")
abstract class SelectViewModelSources : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val visible: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val selectedSources: DirectoryProperty

    @get:OutputDirectory
    abstract val selectedVisible: DirectoryProperty

    @TaskAction
    fun select() {
        val own = scan(sources)
        val other = scan(visible)
        val selected = selectSources(own, other)
        write(selectedSources, own.filter { it in selected })
        write(selectedVisible, other.filter { it in selected })
    }

    private fun scan(files: ConfigurableFileCollection): List<ScannedSource> {
        return kotlinFiles(files).map { ScannedSource(it.readText()) }
    }

    private fun write(directory: DirectoryProperty, selected: List<ScannedSource>) {
        val output = directory.get().asFile
        output.listFiles()?.forEach { it.delete() }
        selected.forEachIndexed { index, source ->
            output.resolve("${index.toString().padStart(6, '0')}.kt").writeText(source.content)
        }
    }
}

private fun kotlinFiles(files: ConfigurableFileCollection): List<File> {
    return files.asFileTree.files.filter { it.name.endsWith(".kt") }.sorted()
}

@CacheableTask
abstract class GenerateViewModelFunctions : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val visible: ConfigurableFileCollection

    @get:Classpath
    abstract val parser: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @get:Inject
    abstract val workers: WorkerExecutor

    @TaskAction
    fun generate() {
        output.get().asFile.listFiles()?.forEach { it.deleteRecursively() }
        val written = kotlinFiles(sources)
        val shared = kotlinFiles(visible)
        if (written.isEmpty()) {
            return
        }
        val queue = workers.classLoaderIsolation {
            it.classpath.from(parser)
        }
        queue.submit(WriteViewModelFunctions::class.java) {
            it.files.set(written.map { file -> file.path })
            it.visible.set(shared.map { file -> file.path })
            it.output.set(output)
        }
    }
}
