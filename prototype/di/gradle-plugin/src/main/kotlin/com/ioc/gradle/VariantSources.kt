package com.ioc.gradle

import com.android.build.api.variant.AndroidComponentsExtension
import com.android.build.api.variant.Component
import org.gradle.api.Project
import org.gradle.api.artifacts.Configuration
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.Directory
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.TaskProvider

internal typealias Sources = List<Provider<out Collection<Directory>>>

fun collectVariantSources(project: Project, sources: (String) -> ConfigurableFileCollection) {
    val components = project.extensions.getByType(AndroidComponentsExtension::class.java)
    components.onVariants(components.selector().all()) { variant ->
        for (component in listOf<Component>(variant) + variant.nestedComponents) {
            sources(component.name).from(
                listOfNotNull(component.sources.java?.all, component.sources.kotlin?.all)
            )
        }
    }
}

private fun written(project: Project, component: Component): Sources {
    val build = project.layout.buildDirectory.get().asFile
    return listOfNotNull(component.sources.java?.static, component.sources.kotlin?.static).map { sources ->
        return@map sources.map { directories -> directories.filterNot { it.asFile.startsWith(build) } }
    }
}

private fun preBuild(component: Component): String {
    return "pre${component.name.replaceFirstChar { it.uppercase() }}Build"
}

internal fun addVariantFunctions(
    project: Project,
    publish: (String, Provider<List<Any>>, String) -> Unit,
    register: (String, Sources, Sources, Configuration, List<String>) -> TaskProvider<GenerateViewModelFunctions>?
) {
    val components = project.extensions.getByType(AndroidComponentsExtension::class.java)
    components.onVariants(components.selector().all()) { variant ->
        val directories = project.provider<List<Any>> {
            return@provider written(project, variant).flatMap { it.get() }
        }
        publish("${variant.name}ApiElements", directories, preBuild(variant))
        for (component in listOf<Component>(variant) + variant.nestedComponents) {
            val kotlin = component.sources.kotlin ?: continue
            val visible = if (component == variant) emptyList() else written(project, variant)
            val sources = written(project, component)
            val before = listOf(preBuild(variant), preBuild(component))
            val task = register(component.name, sources, visible, component.compileConfiguration, before) ?: continue
            kotlin.addGeneratedSourceDirectory(task, GenerateViewModelFunctions::output)
        }
    }
}
