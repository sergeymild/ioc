plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}

subprojects {
    group = "com.ioc"
    version = "0.2"

    val multiplatform = name.startsWith("runtime")
    apply(plugin = if (multiplatform) "org.jetbrains.kotlin.multiplatform" else "org.jetbrains.kotlin.jvm")
    apply(plugin = "maven-publish")

    extensions.configure<org.jetbrains.kotlin.gradle.dsl.KotlinBaseExtension> {
        jvmToolchain(21)
    }
    extensions.configure<PublishingExtension> {
        repositories {
            maven {
                name = "test"
                url = uri(rootProject.layout.buildDirectory.dir("repo"))
            }
        }
    }
}
