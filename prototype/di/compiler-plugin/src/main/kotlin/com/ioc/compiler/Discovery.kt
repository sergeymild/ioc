package com.ioc.compiler

import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.classId
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.name.ClassId

class Header(val id: ClassId, val supertypes: List<ClassId>, val candidate: Boolean = true)

class Hierarchy(
    private val children: Map<ClassId, List<ClassId>>,
    private val candidates: Map<ClassId, Boolean>
) {
    fun isTest(type: ClassId): Boolean {
        return candidates[type] == true
    }

    fun subclasses(type: ClassId): List<ClassId> {
        val found = mutableSetOf<ClassId>()
        val queue = ArrayDeque(listOf(type))
        while (queue.isNotEmpty()) {
            children[queue.removeFirst()].orEmpty()
                .filter { found.add(it) }
                .forEach { queue.add(it) }
        }
        return found.filter { it in candidates }
            .sortedBy { it.asString() }
    }
}

abstract class Discovery {
    protected abstract fun dependencies(): List<List<Header>>

    protected open fun compiled(): List<Header> {
        return emptyList()
    }

    fun hierarchy(module: IrModuleFragment, supertypes: (ClassId) -> List<ClassId>): Hierarchy {
        val modules = dependencies().map { it to isTestCode(it) } + ((compiled() + headers(module)) to true)
        val indexed = modules.flatMap { it.first }
        val children = (indexed + outside(indexed, supertypes))
            .flatMap { header -> header.supertypes.map { it to header.id } }
            .groupBy({ it.first }, { it.second })
        val candidates = modules.flatMap { (headers, test) ->
            return@flatMap headers.filter { it.candidate }.map { it.id to test }
        }
        return Hierarchy(children, candidates.toMap())
    }

    private fun isTestCode(headers: List<Header>): Boolean {
        return headers.any {
            it.id.packageFqName == INDEX_PACKAGE && it.id.shortClassName.asString().startsWith(TEST_MODULE_PREFIX)
        }
    }

    private fun outside(indexed: List<Header>, supertypes: (ClassId) -> List<ClassId>): List<Header> {
        val known = indexed.map { it.id }.toMutableSet()
        val queue = ArrayDeque(indexed.flatMap { it.supertypes })
        val outside = mutableListOf<Header>()
        while (queue.isNotEmpty()) {
            val id = queue.removeFirst()
            if (known.add(id)) {
                val header = Header(id, supertypes(id), false)
                outside.add(header)
                queue.addAll(header.supertypes)
            }
        }
        return outside
    }

    @OptIn(UnsafeDuringIrConstructionAPI::class)
    private fun headers(module: IrModuleFragment): List<Header> {
        val headers = mutableListOf<Header>()
        module.acceptChildrenVoid(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) {
                element.acceptChildrenVoid(this)
            }

            override fun visitClass(declaration: IrClass) {
                val id = declaration.classId
                if (id != null && !id.isLocal) {
                    val supertypes = declaration.superTypes.mapNotNull { it.classOrNull?.owner?.classId }
                    headers.add(Header(id, supertypes))
                }
                super.visitClass(declaration)
            }
        })
        return headers
    }
}
