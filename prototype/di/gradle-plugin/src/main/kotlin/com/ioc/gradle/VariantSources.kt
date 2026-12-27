package com.ioc.gradle

import com.android.build.api.variant.AndroidComponentsExtension
import com.android.build.api.variant.Component
import org.gradle.api.Project
import org.gradle.api.file.ConfigurableFileCollection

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
