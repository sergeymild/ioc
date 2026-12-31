package com.ioc.gradle

private const val QUOTE = "\""
private const val RAW = "\"\"\""

private class Open(val closing: String, val template: String = "")

private val BRACE = Open("}")

internal fun withoutLiterals(source: String): String {
    val code = StringBuilder()
    val open = ArrayDeque<Open>()
    var index = 0
    while (index < source.length) {
        val inside = open.lastOrNull()
        val next = if (inside == null || inside == BRACE) {
            afterCode(source, index, open)
        } else {
            afterText(source, index, inside, open)
        }
        if (inside == null && open.isEmpty() && (next == index + 1 || source[index] == '`')) {
            code.append(source, index, next)
        } else {
            code.append(' ')
        }
        index = next
    }
    return code.toString()
}

private fun afterCode(source: String, index: Int, open: ArrayDeque<Open>): Int {
    val char = source[index]
    return when {
        source.startsWith("//", index) -> after(source, "\n", index)
        source.startsWith("/*", index) -> afterComment(source, index)
        char == '"' -> {
            val closing = if (source.startsWith(RAW, index)) RAW else QUOTE
            var dollars = 0
            while (source.getOrNull(index - dollars - 1) == '$') {
                dollars++
            }
            open.addLast(Open(closing, "$".repeat(maxOf(dollars, 1)) + "{"))
            index + closing.length
        }
        char == '\'' -> after(source, "'", index + if (source.getOrNull(index + 1) == '\\') 3 else 2)
        char == '`' -> after(source, "`", index + 1)
        else -> {
            if (char == '{' && open.isNotEmpty()) {
                open.addLast(BRACE)
            } else if (char == '}') {
                open.removeLastOrNull()
            }
            index + 1
        }
    }
}

private fun afterText(source: String, index: Int, inside: Open, open: ArrayDeque<Open>): Int {
    return when {
        inside.closing == QUOTE && source[index] == '\\' -> index + 2
        source.startsWith(inside.template, index) -> {
            open.addLast(BRACE)
            index + inside.template.length
        }
        source.startsWith(inside.closing, index) -> {
            open.removeLast()
            var end = index + inside.closing.length
            while (inside.closing == RAW && source.getOrNull(end) == '"') {
                end++
            }
            end
        }
        else -> index + 1
    }
}

private fun afterComment(source: String, start: Int): Int {
    var depth = 0
    var index = start
    while (index < source.length) {
        if (source.startsWith("/*", index)) {
            depth++
            index += 2
        } else if (source.startsWith("*/", index)) {
            index += 2
            if (--depth == 0) {
                break
            }
        } else {
            index++
        }
    }
    return index
}

private fun after(source: String, delimiter: String, from: Int): Int {
    val found = source.indexOf(delimiter, from)
    return if (found < 0) source.length else found + delimiter.length
}
