plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.ioc.di")
}

android {
    namespace = "com.example.app"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        minSdk = 24
        targetSdk = 37
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
        create("staging") {
            initWith(getByName("release"))
            matchingFallbacks.add("release")
        }
    }
}

androidComponents {
    onVariants { variant ->
        val name = variant.name.replaceFirstChar(Char::uppercase)
        val catalog = tasks.register<CatalogAssets>("generate${name}CatalogAssets") {
            code.from(
                fileTree(rootDir) {
                    include("*/src/main/kotlin/**", "*/src/commonMain/kotlin/**", "*/src/androidMain/kotlin/**")
                    include("app/src/${variant.name}/kotlin/**")
                }
            )
            generated.from(
                files("build/ioc/${variant.name}/index.txt", "build/ioc/${variant.name}/Graph.kt")
                    .builtBy("compile${name}Kotlin")
            )
        }
        variant.sources.assets?.addGeneratedSourceDirectory(catalog, CatalogAssets::output)
    }
}

dependencies {
    implementation(project(":feature"))
    implementation(project(":wiring"))
    implementation(project(":profile"))
    implementation(project(":network"))
    implementation(project(":compose"))
    implementation(project(":routes"))
    implementation(project(":users"))
    implementation(project(":details"))
    implementation(project(":posts"))
    implementation(project(":kmp-shared"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    debugImplementation(libs.compose.ui.test.manifest)
    testImplementation(libs.compose.ui.test)
    implementation(libs.activity)
    implementation(libs.fragment)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    debugImplementation(libs.recyclerview)
    debugImplementation(libs.viewpager2)
}

abstract class CatalogAssets : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val code: ConfigurableFileCollection

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val generated: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @get:Inject
    abstract val files: FileSystemOperations

    @TaskAction
    fun copy() {
        files.sync {
            into(output)
            includeEmptyDirs = false
            duplicatesStrategy = DuplicatesStrategy.FAIL
            from(code) {
                eachFile { path = "code/${relativePath.segments.first()}/$name" }
            }
            from(generated) {
                into("generated")
            }
        }
    }
}
