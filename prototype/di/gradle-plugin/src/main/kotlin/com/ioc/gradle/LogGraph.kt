package com.ioc.gradle

import org.gradle.api.Action
import org.gradle.api.Task
import org.gradle.api.provider.Provider
import java.io.File

class LogGraph(
    private val label: String,
    private val directory: File,
    private val root: File,
    private val graph: Provider<Boolean>
) : Action<Task> {
    override fun execute(task: Task) {
        val summary = directory.resolve("summary.txt")
        if (!graph.get() || !summary.exists()) {
            return
        }
        val graph = directory.resolve("Graph.kt").relativeTo(root).path
        task.logger.lifecycle("$label: ${summary.readText()} -> $graph")
        directory.resolve("index.txt").forEachLine { task.logger.info(it) }
    }
}
