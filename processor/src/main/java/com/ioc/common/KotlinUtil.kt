package com.ioc.common

import javax.lang.model.element.TypeElement
import kotlin.metadata.KmClass
import kotlin.metadata.jvm.KotlinClassMetadata

object KotlinUtil {
    internal fun kmClassOf(typeElement: TypeElement?): KmClass? {
        typeElement ?: return null
        val metadataAnnotation = typeElement.getAnnotation(Metadata::class.java) ?: return null
        val metadata = try {
            KotlinClassMetadata.readLenient(metadataAnnotation)
        } catch (e: IllegalArgumentException) {
            return null
        }
        return if (metadata is KotlinClassMetadata.Class) {
            metadata.kmClass
        } else {
            // Unsupported
            null
        }
    }
}


inline fun <T> Collection<T>.toMutableMap(consumer: (T) -> String): MutableMap<String, T> {
    val resultMap = mutableMapOf<String, T>()
    for (t in this) resultMap[consumer(t)] = t
    return resultMap
}