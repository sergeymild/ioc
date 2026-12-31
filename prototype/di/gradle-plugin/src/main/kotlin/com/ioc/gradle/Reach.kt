package com.ioc.gradle

import org.objectweb.asm.ClassReader

private const val OBJECT = "java/lang/Object"
private const val ENUM = "java/lang/Enum"
private const val UTF8 = 1
private val DESCRIPTOR = Regex("L([^;<>()\\[]+)[;<]")
private val IDENTIFIER = Regex("[\\p{L}_][\\p{L}\\p{N}_]*")
private val QUOTED = Regex("`([^`\n]+)`")

class ClassRecord(
    val name: String,
    val hash: String,
    val root: Boolean,
    val supertypes: List<String>,
    val requests: List<String>
) {
    fun line(): String {
        return listOf(name, hash, root, supertypes.joinToString(";"), requests.joinToString(";")).joinToString("\t")
    }

    companion object {
        fun parse(line: String): ClassRecord {
            val (name, hash, root, supertypes, requests) = line.split('\t')
            return ClassRecord(name, hash, root.toBoolean(), list(supertypes), list(requests))
        }

        private fun list(text: String): List<String> {
            return text.split(';').filter { it.isNotEmpty() }
        }
    }
}

fun classRecord(bytes: ByteArray): ClassRecord? {
    val abi = abi(bytes.inputStream()) ?: return null
    val original = ClassReader(bytes)
    val name = original.className
    val supertypes = listOfNotNull(original.superName) + original.interfaces
    val texts = texts(ClassReader(abi.bytes)).filter { it != abi.signature }
    val named = (texts + abi.data).filter { '/' in it } + descriptors(abi.data)
    val mentioned = named.map { it.replace('.', '$') } - supertypes.toSet() - name
    val requests = (descriptors(texts) + mentioned)
        .distinct()
        .filter { text -> text.none { it == ';' || it == '\t' || it == '\n' || it == '\r' } }
    val root = name.startsWith("ioc/index/") ||
        abi.kind in FILE_KINDS ||
        texts(original).any { it.startsWith("Lcom/ioc/") }
    return ClassRecord(name, hash(abi.bytes.inputStream()), root, supertypes, requests)
}

fun sourceNames(source: String): Sequence<String> {
    return IDENTIFIER.findAll(source).map { it.value } + QUOTED.findAll(source).map { it.groupValues[1] }
}

fun reachable(records: List<ClassRecord>, named: Set<String>): List<ClassRecord> {
    val classes = records.groupBy { it.name }
    val subtypes = records
        .flatMap { record -> record.supertypes.map { it to record.name } }
        .groupBy({ it.first }, { it.second })
    val reached = mutableSetOf<String>()
    val requested = mutableSetOf<String>()
    val queue = ArrayDeque<String>()

    fun reach(name: String) {
        if (reached.add(name)) {
            queue.add(name)
        }
    }

    fun request(name: String) {
        if (name != OBJECT && name != ENUM && requested.add(name)) {
            reach(name)
            subtypes[name]?.forEach(::request)
        }
    }

    records.filter { it.root }.forEach { reach(it.name) }
    (classes.keys + subtypes.keys)
        .filter { it !in classes || '/' !in it || it.substringAfterLast('/').substringAfterLast('$') in named }
        .forEach(::request)
    while (queue.isNotEmpty()) {
        val name = queue.removeFirst()
        if ('$' in name) {
            reach(name.substringBeforeLast('$'))
        }
        for (record in classes[name].orEmpty()) {
            record.requests.forEach(::request)
            record.supertypes.forEach(::reach)
        }
    }
    return reached.flatMap { classes[it].orEmpty() }
}

private fun descriptors(texts: List<String>): List<String> {
    return texts.flatMap { text -> DESCRIPTOR.findAll(text).map { it.groupValues[1] } }
}

private fun texts(reader: ClassReader): List<String> {
    return (1 until reader.itemCount)
        .map { reader.getItem(it) }
        .filter { it > 0 && reader.readByte(it - 1) == UTF8 }
        .map { offset ->
            val bytes = ByteArray(reader.readUnsignedShort(offset)) { reader.readByte(offset + 2 + it).toByte() }
            return@map bytes.decodeToString()
        }
}
