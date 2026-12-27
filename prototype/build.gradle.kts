buildscript {
    dependencies {
        classpath(libs.android.gradle.plugin)
        classpath(libs.kotlin.gradle.plugin)
        classpath(libs.compose.gradle.plugin)
        classpath(libs.compose.multiplatform.gradle.plugin)
        classpath(libs.serialization.gradle.plugin)
    }
}

plugins {
    id("com.ioc.di") apply false
}
