plugins {
    `java-gradle-plugin`
}

val parser = sourceSets.create("parser")

dependencies {
    compileOnly(libs.kotlin.gradle.plugin.api)
    compileOnly(libs.kotlin.gradle.plugin)
    compileOnly(libs.android.gradle.api)
    compileOnly(parser.output)
    "parserCompileOnly"(libs.kotlin.compiler)
    "parserCompileOnly"(gradleApi())
    implementation(libs.asm)
    implementation(libs.asm.tree)
    implementation(libs.kotlin.metadata)
    testImplementation(gradleTestKit())
    testImplementation(libs.junit)
    testImplementation(parser.output)
    testImplementation(libs.kotlin.compiler)
    testImplementation(project(":runtime"))
    testImplementation(libs.lifecycle.viewmodel.savedstate)
}

kotlin.target.compilations.named("test") {
    associateWith(kotlin.target.compilations.getByName("parser"))
}

gradlePlugin {
    plugins {
        create("di") {
            id = "com.ioc.di"
            implementationClass = "com.ioc.gradle.DiGradlePlugin"
        }
    }
}

tasks.jar {
    manifest.attributes("Implementation-Version" to project.version)
    from(parser.output)
}

tasks.test {
    dependsOn(":runtime:publishAllPublicationsToTestRepository")
    dependsOn(":runtime-compose:publishAllPublicationsToTestRepository")
    dependsOn(":runtime-navigation:publishAllPublicationsToTestRepository")
    dependsOn(":compiler-plugin:publishAllPublicationsToTestRepository")
    dependsOn("publishAllPublicationsToTestRepository")
    inputs.files(rootProject.layout.buildDirectory.dir("repo").map { it.asFileTree.matching { include("**/*.jar") } })
        .withPropertyName("publishedJars")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    maxParallelForks = 4
    systemProperty("version", project.version)
    systemProperty("repo", rootProject.layout.buildDirectory.dir("repo").get().asFile.path)
    systemProperty("testKit", layout.buildDirectory.dir("testkit").get().asFile.path)
    systemProperty("kotlinVersion", libs.versions.kotlin.get())
    systemProperty("agpVersion", libs.versions.agp.get())
    systemProperty("composeVersion", libs.versions.minCompose.get())
    systemProperty("lifecycleVersion", libs.versions.lifecycle.get())
    systemProperty("robolectricVersion", libs.versions.robolectric.get())
    systemProperty("composeMultiplatformVersion", libs.versions.composeMultiplatform.get())
    systemProperty("jetbrainsLifecycleVersion", libs.versions.jetbrainsLifecycle.get())
    systemProperty("iosDevice", providers.gradleProperty("iosDevice").getOrElse(""))
    testLogging {
        events("passed", "failed", "skipped")
    }
}
