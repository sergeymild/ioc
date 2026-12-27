package com.ioc.gradle

import kotlin.metadata.Visibility
import kotlin.metadata.jvm.KotlinClassMetadata
import kotlin.metadata.jvm.Metadata
import kotlin.metadata.jvm.localDelegatedProperties
import kotlin.metadata.visibility
import org.objectweb.asm.AnnotationVisitor
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.FieldVisitor
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes
import org.objectweb.asm.tree.AnnotationNode
import java.io.InputStream

fun abi(input: InputStream): ByteArray? {
    val writer = ClassWriter(0)
    val visitor = AbiVisitor(writer)
    ClassReader(input).accept(visitor, ClassReader.SKIP_CODE or ClassReader.SKIP_DEBUG)
    if (visitor.hidden) {
        return null
    }
    val metadata = visitor.metadata ?: return writer.toByteArray()
    return writer.toByteArray() + publicMetadata(metadata).toByteArray()
}

private fun publicMetadata(annotation: AnnotationNode): String {
    val values = annotation.values.chunked(2).associate { it[0] as String to it[1] }
    val metadata = Metadata(
        kind = values["k"] as Int?,
        metadataVersion = (values["mv"] as List<*>?)?.map { it as Int }?.toIntArray(),
        data1 = strings(values["d1"]),
        data2 = strings(values["d2"]),
        extraString = values["xs"] as String?,
        packageName = values["pn"] as String?,
        extraInt = values["xi"] as Int?
    )
    try {
        return withoutPrivate(metadata).toString()
    } catch (e: IllegalArgumentException) {
        return metadata.toString()
    }
}

private fun strings(value: Any?): Array<String>? {
    return (value as List<*>?)?.map { it as String }?.toTypedArray()
}

private fun withoutPrivate(metadata: Metadata): Metadata {
    val parsed = KotlinClassMetadata.readStrict(metadata)
    val container = when (parsed) {
        is KotlinClassMetadata.Class -> parsed.kmClass.also { it.localDelegatedProperties.clear() }
        is KotlinClassMetadata.FileFacade -> parsed.kmPackage.also { it.localDelegatedProperties.clear() }
        else -> return metadata
    }
    container.functions.removeAll { isPrivate(it.visibility) }
    container.properties.removeAll { isPrivate(it.visibility) }
    container.typeAliases.removeAll { isPrivate(it.visibility) }
    return parsed.write()
}

private fun isPrivate(visibility: Visibility): Boolean {
    return visibility == Visibility.PRIVATE || visibility == Visibility.PRIVATE_TO_THIS
}

private class AbiVisitor(next: ClassVisitor) : ClassVisitor(Opcodes.ASM9, next) {
    var hidden = false
        private set
    var metadata: AnnotationNode? = null
        private set

    override fun visit(
        version: Int,
        access: Int,
        name: String,
        signature: String?,
        superName: String?,
        interfaces: Array<out String>?
    ) {
        hidden = access and Opcodes.ACC_SYNTHETIC != 0
        super.visit(version, access, name, signature, superName, interfaces)
    }

    override fun visitOuterClass(owner: String, name: String?, descriptor: String?) {
        hidden = true
    }

    override fun visitAnnotation(descriptor: String, visible: Boolean): AnnotationVisitor? {
        if (descriptor == "Lkotlin/jvm/internal/SourceDebugExtension;") {
            return null
        }
        if (descriptor == "Lkotlin/Metadata;") {
            return AnnotationNode(Opcodes.ASM9, descriptor).also { metadata = it }
        }
        return super.visitAnnotation(descriptor, visible)
    }

    override fun visitInnerClass(name: String, outerName: String?, innerName: String?, access: Int) {
    }

    override fun visitNestHost(nestHost: String) {
    }

    override fun visitNestMember(nestMember: String) {
    }

    override fun visitField(
        access: Int,
        name: String,
        descriptor: String,
        signature: String?,
        value: Any?
    ): FieldVisitor? {
        if (!visible(access)) {
            return null
        }
        return super.visitField(access, name, descriptor, signature, value)
    }

    override fun visitMethod(
        access: Int,
        name: String,
        descriptor: String,
        signature: String?,
        exceptions: Array<out String>?
    ): MethodVisitor? {
        if (!visible(access) || name == "<clinit>") {
            return null
        }
        return super.visitMethod(access, name, descriptor, signature, exceptions)
    }

    private fun visible(access: Int): Boolean {
        return access and (Opcodes.ACC_PRIVATE or Opcodes.ACC_SYNTHETIC) == 0
    }
}
