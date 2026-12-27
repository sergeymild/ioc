package com.ioc.compiler

import org.jetbrains.kotlin.backend.common.extensions.IrPluginContext
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.DescriptorVisibility
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.expressions.IrClassReference
import org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.util.companionObject
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.fqNameWhenAvailable
import org.jetbrains.kotlin.ir.util.functions
import org.jetbrains.kotlin.ir.util.getAnnotation
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.kotlinFqName

internal class AppScreen(
    val function: IrSimpleFunction,
    val route: IrClass,
    val parameter: IrValueParameter?,
    val fake: Boolean
) {
    val title = titled(checkNotNull(function.fqNameWhenAvailable).asString(), function)
}

internal fun isRoute(type: IrClass): Boolean {
    return isSubclass(type, ROUTE)
}

internal fun isScreenRoute(type: IrClass): Boolean {
    return (type.kind == ClassKind.OBJECT || isConcrete(type)) && isRoute(type)
}

@OptIn(UnsafeDuringIrConstructionAPI::class)
internal fun serializerFunction(type: IrClass): IrSimpleFunction? {
    val holder = if (type.kind == ClassKind.OBJECT) type else type.companionObject() ?: return null
    return holder.functions.find { function ->
        return@find function.name.asString() == "serializer" &&
            function.parameters.none { it.kind == IrParameterKind.Regular }
    }
}

internal fun noSerializer(route: String): String {
    return "The route $route has no serializer. " +
        "Apply the org.jetbrains.kotlin.plugin.serialization Gradle plugin to its module."
}

internal fun screenList(context: IrPluginContext, file: IrFile): IrType {
    val finder = context.finderForSource(file)
    val list = checkNotNull(finder.findClass(LIST))
    return list.typeWith(checkNotNull(finder.findClass(APP_SCREEN)).owner.defaultType)
}

private fun parameters(function: IrSimpleFunction): List<IrValueParameter> {
    return function.parameters.filter { it.kind == IrParameterKind.Regular }
}

@OptIn(UnsafeDuringIrConstructionAPI::class)
private fun namedRoute(function: IrSimpleFunction): IrClass? {
    val named = function.getAnnotation(SCREEN)?.arguments?.get(0) as? IrClassReference
    return named?.classType?.classOrNull?.owner
}

@OptIn(UnsafeDuringIrConstructionAPI::class)
internal fun screenRouteClass(function: IrSimpleFunction): IrClass? {
    return namedRoute(function) ?: parameters(function)
        .filter { it.defaultValue == null }
        .mapNotNull { it.type.classOrNull?.owner }
        .firstOrNull { isRoute(it) }
}

@OptIn(UnsafeDuringIrConstructionAPI::class)
internal fun routeParameter(function: IrSimpleFunction, route: IrClass): IrValueParameter? {
    return parameters(function).firstOrNull { it.type.classOrNull?.owner == route }
}

private fun isShared(visibility: DescriptorVisibility): Boolean {
    return visibility == DescriptorVisibilities.PUBLIC || visibility == DescriptorVisibilities.INTERNAL
}

internal fun routeError(type: IrClass): String? {
    val name = type.kotlinFqName.asString()
    if (type.kind == ClassKind.ENUM_CLASS) {
        return "The route $name is an enum, a route needs a class or object."
    }
    if (!isScreenRoute(type)) {
        return null
    }
    if (type.typeParameters.isNotEmpty()) {
        return "The route $name is generic, a route cannot have type parameters."
    }
    if (!type.hasAnnotation(SERIALIZABLE)) {
        return "The route $name is not @Serializable, the back stack cannot be saved. Add @Serializable to it."
    }
    return noSerializer(name).takeIf { serializerFunction(type) == null }
}

internal fun screenError(function: IrSimpleFunction): String? {
    val name = titled(checkNotNull(function.fqNameWhenAvailable).asString(), function)
    if (function.parent !is IrFile) {
        return "@Screen needs a top-level function, $name is not one."
    }
    if (!isShared(function.visibility)) {
        return "@Screen needs a public or internal function, $name is private."
    }
    if (!function.hasAnnotation(COMPOSABLE)) {
        return "@Screen needs a @Composable function, $name is not one."
    }
    if (function.parameters.any { it.kind != IrParameterKind.Regular } || function.typeParameters.isNotEmpty()) {
        return "@Screen does not support the extension, context or generic function $name."
    }
    val route = screenRouteClass(function)
        ?: return "$name has no route. Add a parameter of its route class or name the class in @Screen."
    if (route.kind == ClassKind.ENUM_CLASS && route.fileOrNull != null) {
        return null
    }
    if (!isScreenRoute(route)) {
        val kind = if (route.kind == ClassKind.ENUM_CLASS) "an enum" else "abstract"
        return "$name needs a route class or object, ${route.fullName} is $kind."
    }
    if (generateSequence(route) { it.parent as? IrClass }.any { !isShared(it.visibility) }) {
        return "$name needs a public or internal route, ${route.fullName} is private."
    }
    val passed = routeParameter(function, route)
    val missing = parameters(function).firstOrNull { it != passed && it.defaultValue == null } ?: return null
    return "$name has the parameter ${missing.name}, which is neither its route nor has a default value. " +
        "Give it a default value, such as inject()."
}
