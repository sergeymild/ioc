plugins {
    id("com.android.library")
    id("com.ioc.di")
}

android {
    namespace = "com.example.data"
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
    implementation(project(":api"))
}
