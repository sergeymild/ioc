package com.ioc.compiler

import org.jetbrains.kotlin.backend.common.extensions.IrGenerationExtension
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.fir.extensions.FirExtensionRegistrarAdapter
import org.jetbrains.kotlin.config.messageCollector
import org.jetbrains.kotlin.config.MessageCollectorAccess
import org.jetbrains.kotlin.cli.jvm.config.jvmClasspathRoots
import org.jetbrains.kotlin.config.JVMConfigurationKeys
import org.jetbrains.kotlin.konan.config.konanLibraries
import org.jetbrains.kotlin.platform.TargetPlatform
import org.jetbrains.kotlin.platform.konan.isNative

@OptIn(ExperimentalCompilerApi::class, MessageCollectorAccess::class)
class DiRegistrar : CompilerPluginRegistrar() {
    override val pluginId = "com.ioc.di"

    override val supportsK2 = true

    override fun ExtensionStorage.registerExtensions(configuration: CompilerConfiguration) {
        val project = configuration.get(PROJECT).orEmpty()
        val discovery = { platform: TargetPlatform? ->
            if (platform?.isNative() == true) {
                KlibDiscovery(configuration.konanLibraries)
            } else {
                JvmDiscovery(
                    configuration.get(JVMConfigurationKeys.OUTPUT_DIRECTORY),
                    configuration.jvmClasspathRoots
                )
            }
        }
        val test = configuration.get(TEST).toBoolean()
        FirExtensionRegistrarAdapter.registerExtension(IndexFirRegistrar(project, test))
        IrGenerationExtension.registerExtension(
            IndexIrExtension(
                configuration.get(REPORT),
                test,
                configuration.get(MULTIPLATFORM).toBoolean(),
                configuration.messageCollector,
                discovery
            )
        )
    }
}
