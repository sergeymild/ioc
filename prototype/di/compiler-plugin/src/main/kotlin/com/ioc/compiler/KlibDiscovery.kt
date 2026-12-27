package com.ioc.compiler

import org.jetbrains.kotlin.library.KotlinLibrary
import org.jetbrains.kotlin.library.components.metadata
import org.jetbrains.kotlin.library.loader.KlibLoader
import org.jetbrains.kotlin.metadata.ProtoBuf
import org.jetbrains.kotlin.metadata.deserialization.NameResolverImpl
import org.jetbrains.kotlin.metadata.deserialization.TypeTable
import org.jetbrains.kotlin.metadata.deserialization.supertypes
import org.jetbrains.kotlin.name.ClassId

class KlibDiscovery(private val paths: List<String>) : Discovery() {
    override fun dependencies(): List<List<Header>> {
        return KlibLoader { libraryPaths(paths) }.load().librariesStdlibFirst
            .filter { INDEX_PACKAGE.asString() in it.metadata.getPackageNames() }
            .map(::read)
    }

    private fun read(library: KotlinLibrary): List<Header> {
        val metadata = library.metadata
        return metadata.getPackageNames().flatMap { packageName ->
            return@flatMap metadata.getPackageFragmentNames(packageName).flatMap {
                return@flatMap headers(ProtoBuf.PackageFragment.parseFrom(metadata.getPackageFragment(packageName, it)))
            }
        }
    }

    private fun headers(fragment: ProtoBuf.PackageFragment): List<Header> {
        val names = NameResolverImpl(fragment.strings, fragment.qualifiedNames)
        val classId = { index: Int ->
            ClassId.fromString(names.getQualifiedClassName(index), names.isLocalClassName(index))
        }
        return fragment.class_List.map { declared ->
            val supertypes = declared.supertypes(TypeTable(declared.typeTable))
                .filter { it.hasClassName() }
                .map { classId(it.className) }
            return@map Header(classId(declared.fqName), supertypes)
        }
    }
}
