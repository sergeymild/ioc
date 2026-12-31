package com.ioc.gradle

private val PRIMITIVES = listOf("Boolean", "Byte", "Short", "Int", "Long", "Float", "Double", "Char")
private val UNSIGNED = listOf("UByte", "UShort", "UInt", "ULong")
private val RANGES = listOf("IntRange", "LongRange", "CharRange", "UIntRange", "ULongRange")
private val COLLECTIONS = listOf(
    "Iterable",
    "MutableIterable",
    "Collection",
    "MutableCollection",
    "List",
    "MutableList",
    "ArrayList",
    "Set",
    "MutableSet",
    "HashSet",
    "LinkedHashSet",
    "Map",
    "MutableMap",
    "HashMap",
    "LinkedHashMap"
)
val DATA_TYPES = (PRIMITIVES + UNSIGNED + listOf("String", "CharSequence", "Array", "Pair", "Triple"))
    .plus((PRIMITIVES + UNSIGNED).map { "${it}Array" })
    .map { "kotlin.$it" }
    .plus(COLLECTIONS.map { "kotlin.collections.$it" })
    .plus(RANGES.map { "kotlin.ranges.$it" })
    .plus("kotlin.time.Duration")
    .toSet()
