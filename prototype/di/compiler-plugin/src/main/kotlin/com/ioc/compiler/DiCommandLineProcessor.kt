package com.ioc.compiler

import org.jetbrains.kotlin.compiler.plugin.AbstractCliOption
import org.jetbrains.kotlin.compiler.plugin.CliOption
import org.jetbrains.kotlin.compiler.plugin.CommandLineProcessor
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.config.CompilerConfigurationKey

val REPORT = CompilerConfigurationKey.create<String>("report")
val TEST = CompilerConfigurationKey.create<String>("test")
val PROJECT = CompilerConfigurationKey.create<String>("project")
val MULTIPLATFORM = CompilerConfigurationKey.create<String>("multiplatform")

@OptIn(ExperimentalCompilerApi::class)
class DiCommandLineProcessor : CommandLineProcessor {
    override val pluginId = "com.ioc.di"

    override val pluginOptions = listOf(
        CliOption("report", "<path>", "File listing the graph edges", required = false),
        CliOption("test", "<boolean>", "Whether tests are compiled", required = false),
        CliOption("project", "<path>", "Path of the module in the build", required = false),
        CliOption("multiplatform", "<boolean>", "Whether the module is multiplatform", required = false)
    )

    override fun processOption(
        option: AbstractCliOption,
        value: String,
        configuration: CompilerConfiguration
    ) {
        val key = when (option.optionName) {
            "test" -> TEST
            "project" -> PROJECT
            "multiplatform" -> MULTIPLATFORM
            else -> REPORT
        }
        configuration.put(key, value)
    }
}
