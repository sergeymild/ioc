package com.ioc.compiler

import java.io.File
import java.util.zip.ZipFile
import org.jetbrains.kotlin.builtins.jvm.JavaToKotlinClassMap
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.org.objectweb.asm.AnnotationVisitor
import org.jetbrains.org.objectweb.asm.ClassReader
import org.jetbrains.org.objectweb.asm.ClassVisitor
import org.jetbrains.org.objectweb.asm.Opcodes

private val INDEX_DIRECTORY = INDEX_PACKAGE.asString().replace('.', '/')
private const val METADATA = "Lkotlin/Metadata;"
private const val CLASS_KIND = 1

class JvmDiscovery(
    private val output: File?,
    private val classpath: List<File>
) : Discovery() {
    override fun dependencies(): List<List<Header>> {
        return classpath.filter(::marked).map(::read)
    }

    override fun compiled(): List<Header> {
        return output?.let(::read).orEmpty()
    }

    private fun marked(root: File): Boolean {
        if (root.isDirectory) {
            return File(root, INDEX_DIRECTORY).list().orEmpty().any(::isMarker)
        }
        if (root.extension != "jar") {
            return false
        }
        return ZipFile(root).use { zip ->
            zip.entries().asSequence().any { isMarker(it.name.removePrefix("$INDEX_DIRECTORY/")) }
        }
    }

    private fun isMarker(name: String): Boolean {
        return name.startsWith(MODULE_PREFIX) || name.startsWith(TEST_MODULE_PREFIX)
    }

    private fun read(root: File): List<Header> {
        if (root.isDirectory) {
            return root.walk()
                .filter { it.extension == "class" }
                .mapNotNull { header(it.readBytes()) }
                .toList()
        }
        return ZipFile(root).use { zip ->
            zip.entries().asSequence()
                .filter { it.name.endsWith(".class") }
                .mapNotNull { header(zip.getInputStream(it).readBytes()) }
                .toList()
        }
    }

    private fun header(bytes: ByteArray): Header? {
        val visitor = HeaderVisitor()
        ClassReader(bytes).accept(visitor, ClassReader.SKIP_CODE or ClassReader.SKIP_DEBUG or ClassReader.SKIP_FRAMES)
        return visitor.header()
    }
}

private class HeaderVisitor : ClassVisitor(Opcodes.API_VERSION) {
    private lateinit var name: String
    private var supertypes = emptyList<String>()
    private val nested = mutableMapOf<String, Pair<String?, String?>>()
    private var kind: Int? = null

    override fun visit(
        version: Int,
        access: Int,
        name: String,
        signature: String?,
        superName: String?,
        interfaces: Array<out String>
    ) {
        this.name = name
        supertypes = listOfNotNull(superName) + interfaces
    }

    override fun visitInnerClass(name: String, outerName: String?, innerName: String?, access: Int) {
        nested[name] = outerName to innerName
    }

    override fun visitAnnotation(descriptor: String, visible: Boolean): AnnotationVisitor? {
        if (descriptor != METADATA) {
            return null
        }
        return object : AnnotationVisitor(Opcodes.API_VERSION) {
            override fun visit(name: String, value: Any) {
                if (name == "k") {
                    kind = value as Int
                }
            }
        }
    }

    fun header(): Header? {
        val id = classId(name) ?: return null
        return Header(id, supertypes.mapNotNull(::classId), kind == CLASS_KIND)
    }

    private fun classId(name: String): ClassId? {
        val entry = nested[name]
        val id = if (entry == null) {
            val packageName = name.substringBeforeLast('/', "").replace('/', '.')
            ClassId(FqName(packageName), Name.identifier(name.substringAfterLast('/')))
        } else {
            val (outerName, innerName) = entry
            val outer = outerName?.let(::classId) ?: return null
            outer.createNestedClassId(Name.identifier(innerName ?: return null))
        }
        return JavaToKotlinClassMap.mapJavaToKotlin(id.asSingleFqName()) ?: id
    }
}
