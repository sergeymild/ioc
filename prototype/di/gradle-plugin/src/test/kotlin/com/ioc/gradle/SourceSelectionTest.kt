package com.ioc.gradle

import org.jetbrains.kotlin.cli.extensionsStorage
import org.jetbrains.kotlin.cli.jvm.compiler.EnvironmentConfigFiles
import org.jetbrains.kotlin.cli.jvm.compiler.KotlinCoreEnvironment
import org.jetbrains.kotlin.com.intellij.openapi.util.Disposer
import org.jetbrains.kotlin.compiler.plugin.CompilerPluginRegistrar
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.jetbrains.kotlin.config.CompilerConfiguration
import org.jetbrains.kotlin.psi.KtPsiFactory
import org.junit.Assert.assertEquals
import org.junit.Test

private class Case(val name: String, val own: List<ScannedSource>, val visible: List<ScannedSource>)

class SourceSelectionTest {
    @Test
    fun `generates from the selection what it generates from all sources`() {
        val disposable = Disposer.newDisposable()
        try {
            val factory = factory(disposable)
            val results = cases().map { case ->
                val selected = selectSources(case.own, case.visible)
                val all = generated(factory, case.own, case.visible)
                val some = generated(factory, case.own.filter { it in selected }, case.visible.filter { it in selected })
                return@map Triple(case.name, all, some)
            }

            assertEquals(emptyList<String>(), results.filter { it.second.isEmpty() }.map { it.first })
            assertEquals(emptyList<String>(), results.filter { it.second != it.third }.map { it.first })
        } finally {
            Disposer.dispose(disposable)
        }
    }

    private fun cases(): List<Case> {
        val text = checkNotNull(javaClass.getResource("/selection.txt")).readText()
        return text.split(Regex("(?m)^#### ")).drop(1).map { case ->
            val sources = case.split(Regex("(?m)^-- ")).drop(1).map {
                return@map it.substringBefore('\n') to ScannedSource(it.substringAfter('\n'))
            }
            val (own, visible) = sources.partition { it.first == "own" }
            return@map Case(case.substringBefore('\n'), own.map { it.second }, visible.map { it.second })
        }
    }

    @OptIn(
        org.jetbrains.kotlin.K1Deprecation::class,
        org.jetbrains.kotlin.CoreEnvironmentDeprecation::class,
        CompilerConfiguration.Internals::class,
        ExperimentalCompilerApi::class
    )
    private fun factory(disposable: org.jetbrains.kotlin.com.intellij.openapi.Disposable): KtPsiFactory {
        val configuration = CompilerConfiguration()
        configuration.extensionsStorage = CompilerPluginRegistrar.ExtensionStorage()
        val environment = KotlinCoreEnvironment.createForProduction(
            disposable,
            configuration,
            EnvironmentConfigFiles.JVM_CONFIG_FILES
        )
        return KtPsiFactory(environment.project, false)
    }

    private fun generated(factory: KtPsiFactory, own: List<ScannedSource>, visible: List<ScannedSource>): List<String> {
        val written = own.map { factory.createFile("Source.kt", it.content) }
        val module = ModuleSources(written + visible.map { factory.createFile("Source.kt", it.content) })
        return written.flatMap { module.functions(it) }.map { it.content }.sorted()
    }
}
