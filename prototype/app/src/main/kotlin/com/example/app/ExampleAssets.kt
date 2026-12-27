package com.example.app

import android.content.res.AssetManager

class SourceFile(val path: String, val text: String)

class ExampleAssets(private val assets: AssetManager, private val example: Example) {
    val code = example.code.map { SourceFile(it, declarations(it)) }

    val generated = listOf(
        SourceFile("index.txt", index()),
        SourceFile("Graph.kt", graph())
    )

    private fun declarations(path: String): String {
        return read("code/$path").lines()
            .dropWhile { it.isEmpty() || it.startsWith("package ") || it.startsWith("import ") }
            .joinToString("\n")
    }

    private fun index(): String {
        return read("generated/index.txt").lines()
            .filter(::belongs)
            .joinToString("\n")
    }

    private fun graph(): String {
        return read("generated/Graph.kt").split("\n\n")
            .filter { it.lines().first().removePrefix("// ").split(", ").any(::belongs) }
            .joinToString("\n\n")
    }

    private fun belongs(request: String): Boolean {
        return example.requests.any(request::startsWith)
    }

    private fun read(path: String): String {
        return assets.open(path).bufferedReader().use { it.readText() }.trimEnd()
    }
}
