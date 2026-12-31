package com.ioc.gradle

import org.junit.Assert.assertFalse
import org.junit.Test
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Opcodes

class AbiTest {
    @Test
    fun `hashes unreadable metadata as is`() {
        val first = checkNotNull(abi(unreadable("first").inputStream())).bytes
        val second = checkNotNull(abi(unreadable("second").inputStream())).bytes

        assertFalse(first.contentEquals(second))
    }

    private fun unreadable(data: String): ByteArray {
        val writer = ClassWriter(0)
        writer.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, "Sample", null, "java/lang/Object", null)
        val metadata = writer.visitAnnotation("Lkotlin/Metadata;", true)
        metadata.visit("k", 1)
        metadata.visit("mv", intArrayOf(2, 5, 0))
        val strings = metadata.visitArray("d1")
        strings.visit(null, data)
        strings.visitEnd()
        metadata.visitEnd()
        writer.visitEnd()
        return writer.toByteArray()
    }
}
