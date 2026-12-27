plugins {
    id("com.android.library")
    id("com.ioc.di")
}

android {
    namespace = "com.example.profile"
    compileSdk = 37

    defaultConfig {
        minSdk = 24
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

dependencies {
    api(project(":api"))
    api(libs.fragment)
    implementation(libs.lifecycle.viewmodel.savedstate)
    testImplementation(libs.junit)
}
