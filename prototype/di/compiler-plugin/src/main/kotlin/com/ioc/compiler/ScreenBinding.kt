package com.ioc.compiler

import org.jetbrains.kotlin.ir.declarations.IrAnnotationContainer
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.kotlinFqName

private const val COMPOSE_UI = "androidx.compose.ui:ui"

internal class ScreenBinding(
    nodes: Collection<Node>,
    private val resolved: Map<Key, Pair<IrClass, Node>>,
    private val fragmentActivity: IrClass?,
    private val test: Boolean,
    private val reject: (String) -> Unit
) {
    private val needed = nodes.filter { it.fromScreen }.associateWith { setOf(it.source.type) }.toMutableMap()
    private val reported = mutableSetOf<Node>()

    init {
        do {
            var changed = false
            for (node in nodes.filterNot { it.fromScreen }) {
                val found = node.parameters.flatMap { parameter -> needs(parameter) }.toSet()
                if (found.size > needed[node].orEmpty().size) {
                    needed[node] = found
                    changed = true
                }
            }
        } while (changed)
    }

    operator fun contains(node: Node): Boolean {
        return node in needed
    }

    private fun boundNode(request: Request): Node? {
        if (request.default || request.passed || request.target == null) {
            return null
        }
        return resolved[request.key]?.second?.takeIf { it in needed }
    }

    private fun needs(request: Request): Set<IrClass> {
        return boundNode(request)?.let { needed.getValue(it) }.orEmpty()
    }

    fun check(sites: List<Request>) {
        for (site in sites) {
            val node = boundNode(site) ?: continue
            val kept = steps(node, listOf(site), ::isKeeper).filter { isKeeper(it.node) }.toList()
            if (kept.isNotEmpty()) {
                kept.filter { reported.add(it.node) }.forEach(::rejectKept)
                continue
            }
            val owner = site.owner.declaration as? IrClass
            if (owner == null) {
                if (site.withoutScreen) {
                    rejectWithoutComposeUi(node, site)
                }
            } else if (isKeeper(owner, owner)) {
                rejectKept(node, listOf(site), owner.fullName, owner, provided = false)
            } else if (!isScreenClass(owner)) {
                rejectWithoutScreen(node, site, owner)
            } else {
                needed.getValue(node).filter { it.id != CONTEXT }.forEach { rejectOtherActivity(node, site, owner, it) }
            }
        }
    }

    private fun steps(start: Node, path: List<Request>, last: (Node) -> Boolean): Sequence<Step> {
        val queue = ArrayDeque(listOf(Step(start, path, null)))
        val seen = mutableSetOf(start)
        return generateSequence { queue.removeFirstOrNull() }.onEach { step ->
            if (last(step.node)) {
                return@onEach
            }
            for (parameter in step.node.parameters) {
                val next = boundNode(parameter) ?: continue
                if (seen.add(next)) {
                    queue.add(Step(next, step.path + parameter, step.node.source.title))
                }
            }
        }
    }

    private fun isKeeper(node: Node): Boolean {
        return isKeeper(node.source.named.declaration, node.source.type)
    }

    private fun isKeeper(declaration: IrAnnotationContainer, type: IrClass): Boolean {
        return declaration.hasAnnotation(SINGLETON) || isViewModel(type)
    }

    private fun rejectKept(step: Step) {
        val source = step.node.source
        rejectKept(step.node, step.path, source.title, source.type, source.provided)
    }

    private fun rejectKept(node: Node, path: List<Request>, keeper: String, type: IrClass, provided: Boolean) {
        val wanted = needed.getValue(node).first()
        val trail = trail(node, path, wanted)
        val asker = trail.asker ?: keeper
        val kept = when {
            isViewModel(type) -> "the ViewModel $keeper"
            provided -> "the @Singleton function $keeper"
            else -> "the @Singleton class $keeper"
        }
        val hint = if (isViewModel(type)) {
            "Request it in the screen and pass what the ViewModel needs to a function of it."
        } else {
            "Remove @Singleton or request it outside of $keeper."
        }
        val reason = "$asker needs ${described(wanted)} of a screen, but $kept keeps it."
        reject(Failure(reason, " $hint", trail.names).message)
    }

    private fun rejectWithoutScreen(node: Node, site: Request, owner: IrClass) {
        val wanted = needed.getValue(node).first()
        val trail = trail(node, listOf(site), wanted)
        val fake = if (wanted.id == CONTEXT) "@Dependency @ScreenContext" else "@Dependency"
        val provide = if (test) " In a test, add a $fake function or property that returns it." else ""
        val reason = "${trail.asker ?: site.name} needs ${described(wanted)} of a screen, " +
            "but ${owner.fullName} is not an activity, a fragment or a View."
        val hint = " Request it in an activity, a fragment, a View or with inject().$provide"
        reject(Failure(reason, hint, trail.names).message)
    }

    private fun rejectWithoutComposeUi(node: Node, site: Request) {
        val wanted = needed.getValue(node).first()
        val trail = trail(node, listOf(site), wanted)
        val reason = "${trail.asker ?: site.name} needs ${described(wanted)} of a screen, " +
            "but the module of ${site.name} has no $COMPOSE_UI to take it from."
        reject(Failure(reason, " Add $COMPOSE_UI to that module.", trail.names).message)
    }

    private fun rejectOtherActivity(node: Node, site: Request, owner: IrClass, wanted: IrClass) {
        val name = wanted.fullName
        val trail = trail(node, listOf(site), wanted)
        val asker = trail.asker ?: site.name
        if (isSubclass(owner, ACTIVITY)) {
            if (isSubclass(owner, wanted.kotlinFqName)) {
                return
            }
            val reason = "$asker needs $name, but ${owner.fullName} is not one."
            reject(Failure(reason, " Extend $name or request android.app.Activity.", trail.names).message)
            return
        }
        val host = fragmentActivity ?: return
        if (!isSubclass(owner, FRAGMENT) || isSubclass(host, wanted.kotlinFqName) || isSubclass(wanted, host.kotlinFqName)) {
            return
        }
        val reason = "$asker needs $name, but the activity of the fragment ${owner.fullName} " +
            "is ${host.fullName}, never $name."
        reject(Failure(reason, " Request ${host.fullName} or android.app.Activity.", trail.names).message)
    }

    private fun described(wanted: IrClass): String {
        return if (wanted.id == CONTEXT) "the context" else "the activity"
    }

    private fun trail(start: Node, path: List<Request>, wanted: IrClass): Step {
        return steps(start, path) { false }.first { it.node.fromScreen && it.node.source.type == wanted }
    }

    private class Step(
        val node: Node,
        val path: List<Request>,
        val asker: String?
    ) {
        val names: List<String>
            get() = path.map { it.name }
    }
}
