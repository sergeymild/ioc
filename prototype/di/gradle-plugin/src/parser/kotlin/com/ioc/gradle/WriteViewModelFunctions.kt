package com.ioc.gradle

import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.workers.WorkAction
import org.gradle.workers.WorkParameters
import org.jetbrains.kotlin.CoreEnvironmentDeprecation
import org.jetbrains.kotlin.K1Deprecation
import org.jetbrains.kotlin.cli.extensionsStorage
import org.jetbrains.kotlin.cli.jvm.compiler.EnvironmentConfigFiles
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.jetbrains.kotlin.com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtPsiFactory
import org.jetbrains.kotlin.name.render
import java.io.File

interface ViewModelFunctionParameters : WorkParameters {
    val files: ListProperty<String>
    val visible: ListProperty<String>
    val output: DirectoryProperty
}

abstract class WriteViewModelFunctions : WorkAction<ViewModelFunctionParameters> {
    @OptIn(
        K1Deprecation::class,
        CoreEnvironmentDeprecation::class,
        CompilerConfiguration.Internals::class,
        ExperimentalCompilerApi::class
    )
    override fun execute() {
        val disposable = Disposer.newDisposable()
        try {
            val configuration = CompilerConfiguration()
            configuration.extensionsStorage = CompilerPluginRegistrar.ExtensionStorage()
            val environment = KotlinCoreEnvironment.createForProduction(
                disposable,
                configuration,
                EnvironmentConfigFiles.JVM_CONFIG_FILES
            )
            val factory = KtPsiFactory(environment.project, false)
            write(factory)
        } finally {
            Disposer.dispose(disposable)
        }
    }

    private fun write(factory: KtPsiFactory) {
        val written = parameters.files.get().map { parse(factory, it) }
        val visible = parameters.visible.get().map { parse(factory, it) }
        val module = ModuleSources(written + visible)
        val functions = written.flatMap { module.functions(it) }
        for (same in functions.groupBy { it.packageName to it.name }.values) {
            val first = same.minBy { it.model }
            val content = if (same.size == 1) first.content else clash(first, same.map { it.model }.sorted())
            parameters.output.get().asFile.resolve("${first.model}Injections.kt").writeText(content)
        }
    }

    private fun clash(function: GeneratedFunction, models: List<String>): String {
        val name = function.name
        val message = "$name() is not generated, ${models.joinToString(" and ")} would both get this name. " +
            "Rename one of them."
        return buildString {
            if (!function.packageName.isRoot) {
                appendLine("package ${function.packageName.render()}")
                appendLine()
            }
            appendLine("@Deprecated(\"$message\", level = DeprecationLevel.ERROR)")
            appendLine("public fun $name(vararg arguments: Any?): Nothing {")
            appendLine("    error(\"$message\")")
            appendLine("}")
        }
    }

    private fun parse(factory: KtPsiFactory, path: String): KtFile {
        val source = File(path)
        return factory.createFile(source.name, source.readText().replace("\r\n", "\n"))
    }
}
