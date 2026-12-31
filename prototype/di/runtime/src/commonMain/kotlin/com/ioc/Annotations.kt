package com.ioc

@Target(AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY)
annotation class Dependency

@Target(AnnotationTarget.FIELD)
annotation class Inject

@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.FUNCTION)
annotation class PassedArguments(vararg val names: String)

@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
annotation class Singleton

@Target(
    AnnotationTarget.CLASS,
    AnnotationTarget.FUNCTION,
    AnnotationTarget.PROPERTY,
    AnnotationTarget.FIELD,
    AnnotationTarget.VALUE_PARAMETER,
    AnnotationTarget.LOCAL_VARIABLE
)
annotation class Qualifier(val value: String = "")

@Qualifier
@Target(
    AnnotationTarget.FUNCTION,
    AnnotationTarget.PROPERTY,
    AnnotationTarget.FIELD,
    AnnotationTarget.VALUE_PARAMETER,
    AnnotationTarget.LOCAL_VARIABLE
)
annotation class ScreenContext

annotation class IndexEntry(
    val type: String,
    val fields: Array<String>,
    val fieldTypes: Array<String>,
    val fieldQualifiers: Array<String>,
    val lazyFields: Array<String>
)

annotation class IndexProvider(val name: String)

@Target(AnnotationTarget.FUNCTION, AnnotationTarget.PROPERTY)
annotation class TestCode

annotation class IndexCalls(
    val packageName: String,
    val owners: Array<String>,
    val members: Array<String>,
    val types: Array<String>,
    val qualifiers: Array<String>,
    val lazy: Array<String>,
    val routes: Array<String>,
    val values: Array<String>,
    val withoutScreen: Array<String>
)

@Target(AnnotationTarget.CLASS, AnnotationTarget.VALUE_PARAMETER)
annotation class StoredQualifiers(val values: Array<String>)
