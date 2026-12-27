@file:OptIn(ExperimentalCompilerApi::class)

package com.ioc.compiler

import androidx.compose.compiler.plugins.kotlin.ComposeCommandLineProcessor
import androidx.compose.compiler.plugins.kotlin.ComposePluginRegistrar
import com.tschuchort.compiletesting.JvmCompilationResult
import com.tschuchort.compiletesting.KotlinCompilation
import com.tschuchort.compiletesting.PluginOption
import com.tschuchort.compiletesting.SourceFile
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.jetbrains.kotlinx.serialization.compiler.extensions.SerializationComponentRegistrar
import org.junit.Assert.assertEquals
import java.io.File

fun compile(
    code: String,
    directory: File,
    test: Boolean = false,
    library: JvmCompilationResult? = null,
    graph: Boolean = true,
    name: String = "Test.kt",
    packages: Map<String, String> = emptyMap(),
    header: String = "package test",
    compose: Boolean = false,
    plugin: Boolean = true,
    metrics: File? = null,
    composeFirst: Boolean = false,
    serialization: Boolean = false,
    multiplatform: Boolean = false,
    libraries: List<JvmCompilationResult> = emptyList()
): JvmCompilationResult {
    val compilation = KotlinCompilation()
    compilation.workingDir = directory
    compilation.jvmTarget = "21"
    val source = SourceFile.kotlin(
        name,
        "$header\n\nimport com.ioc.Dependency\nimport com.ioc.Inject\nimport com.ioc.Qualifier\n" +
            "import com.ioc.Singleton\n\n" + code.trimIndent()
    )
    val anchor = SourceFile.kotlin("Graph.kt", "package com.ioc.generated\n\nclass Graph")
    val others = packages.map { (other, content) ->
        return@map SourceFile.kotlin(
            "$other.kt",
            "package $other\n\nimport com.ioc.Dependency\nimport com.ioc.Inject\nimport com.ioc.Qualifier\n\n" +
                content.trimIndent()
        )
    }
    compilation.sources = listOfNotNull(anchor.takeIf { graph }, source) + others
    val registrars = listOfNotNull(
        DiRegistrar().takeIf { plugin },
        ComposePluginRegistrar().takeIf { compose },
        SerializationComponentRegistrar().takeIf { serialization }
    )
    compilation.compilerPluginRegistrars = if (composeFirst) registrars.reversed() else registrars
    compilation.commandLineProcessors = listOfNotNull(
        DiCommandLineProcessor().takeIf { plugin },
        ComposeCommandLineProcessor().takeIf { compose }
    )
    val report = PluginOption("com.ioc.di", "report", File(directory, "report.txt").path)
    compilation.pluginOptions = listOfNotNull(
        report.takeIf { graph && plugin },
        PluginOption("com.ioc.di", "test", test.toString()).takeIf { plugin },
        PluginOption("com.ioc.di", "multiplatform", multiplatform.toString()).takeIf { plugin },
        metrics?.let { PluginOption("androidx.compose.compiler.plugins.kotlin", "reportsDestination", it.path) }
    )
    compilation.classpaths = (listOfNotNull(library) + libraries).map { it.outputDirectory }
    compilation.inheritClassPath = true
    return compilation.compile()
}

fun JvmCompilationResult.create(name: String): Any {
    assertEquals(messages, KotlinCompilation.ExitCode.OK, exitCode)
    return classLoader.loadClass("test.$name").getDeclaredConstructor().newInstance()
}

fun Any.read(name: String): Any {
    val getter = "get" + name.replaceFirstChar { it.uppercase() }
    return javaClass.getMethod(getter).invoke(this)
}
