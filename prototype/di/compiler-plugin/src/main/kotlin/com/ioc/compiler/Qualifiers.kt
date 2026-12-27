package com.ioc.compiler

import org.jetbrains.kotlin.ir.declarations.IrAnnotationContainer
import org.jetbrains.kotlin.ir.expressions.IrClassReference
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetEnumValue
import org.jetbrains.kotlin.ir.expressions.IrVararg
import org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.ir.util.render

@OptIn(UnsafeDuringIrConstructionAPI::class)
fun qualifiers(vararg targets: IrAnnotationContainer?): List<String> {
    return targets.filterNotNull()
        .flatMap { it.annotations }
        .filter {
            val type = it.symbol.owner.parentAsClass
            return@filter type.kotlinFqName == QUALIFIER || type.hasAnnotation(QUALIFIER)
        }
        .map { render(it) }
        .distinct()
}

fun qualifier(place: String, error: (String) -> Unit, found: List<String>): String? {
    if (found.size > 1) {
        val labels = found.map { label(it, found) }.sorted().joinToString()
        error("Several qualifiers on $place: $labels.")
    }
    return found.firstOrNull()
}

fun label(qualifier: String, shown: List<String?> = emptyList()): String {
    val name = annotationName(qualifier)
    val short = name.substringAfterLast('.')
    val namesakes = shown.filterNotNull()
        .map { annotationName(it) }
        .distinct()
        .count { it.substringAfterLast('.') == short }
    return "@" + (if (namesakes > 1) name else short) + qualifier.removePrefix(name)
}

fun prefix(qualifier: String?, shown: List<String?> = emptyList()): String {
    return qualifier?.let { "${label(it, shown)} " }.orEmpty()
}

private fun annotationName(qualifier: String): String {
    return qualifier.takeWhile { it != '(' && it != '<' }
}

fun literal(value: String): String {
    val escaped = value
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\n")
        .replace("\r", "\\r")
    return "\"$escaped\""
}

@OptIn(UnsafeDuringIrConstructionAPI::class)
private fun render(expression: IrExpression): String {
    return when (expression) {
        is IrConstructorCall -> {
            val constructor = expression.symbol.owner
            val types = expression.typeArguments.map { it?.render() }
            val generic = if (types.isEmpty()) "" else types.joinToString(prefix = "<", postfix = ">")
            val name = constructor.parentAsClass.kotlinFqName.asString() + generic
            val arguments = arguments(expression).map { argument ->
                return@map argument?.let { render(it) } ?: "[]"
            }
            if (arguments.isEmpty()) name else "$name(${arguments.joinToString()})"
        }
        is IrConst -> {
            val value = expression.value
            if (value is String || value is Char) literal(value.toString()) else value.toString()
        }
        is IrGetEnumValue -> expression.symbol.owner.name.asString()
        is IrClassReference -> "${className(expression.classType)}::class"
        is IrVararg -> expression.elements.joinToString(prefix = "[", postfix = "]") {
            return@joinToString render(it as IrExpression)
        }
        else -> error("Unsupported qualifier argument $expression")
    }
}

fun isLostInOtherModules(expression: IrExpression): Boolean {
    return when (expression) {
        is IrClassReference -> expression.classType.classFqName == ARRAY
        is IrVararg -> expression.elements.any { isLostInOtherModules(it as IrExpression) }
        is IrConstructorCall -> expression.typeArguments.isNotEmpty() ||
            arguments(expression).filterNotNull().any { isLostInOtherModules(it) }
        else -> false
    }
}

@OptIn(UnsafeDuringIrConstructionAPI::class)
private fun arguments(call: IrConstructorCall): List<IrExpression?> {
    return call.symbol.owner.parameters.mapIndexed { index, parameter ->
        return@mapIndexed call.arguments[index] ?: parameter.defaultValue?.expression
    }
}

private fun className(type: IrType): String {
    val name = type.classFqName
    if (name != ARRAY) {
        return name.toString()
    }
    val element = (type as IrSimpleType).arguments.single() as IrTypeProjection
    return "$name<${className(element.type)}>"
}
