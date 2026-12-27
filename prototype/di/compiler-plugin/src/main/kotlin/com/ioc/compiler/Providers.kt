package com.ioc.compiler

import java.io.File
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.fir.declarations.utils.klibSourceFile
import org.jetbrains.kotlin.fir.lazy.AbstractFir2IrLazyDeclaration
import org.jetbrains.kotlin.ir.util.getPackageFragment
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithName
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithVisibility
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.symbols.UnsafeDuringIrConstructionAPI
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.util.fqNameWhenAvailable
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.load.kotlin.PackagePartClassUtils
import org.jetbrains.kotlin.load.kotlin.JvmPackagePartSource
import org.jetbrains.kotlin.ir.util.getAnnotation
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.name.Name

internal data class Named(
    val declaration: IrDeclarationWithName,
    val shortName: String,
    val fullName: String
)

internal fun named(type: IrClass): Named {
    return Named(type, type.shortName, type.fullName)
}

internal class Source(
    val function: IrFunction,
    val type: IrClass,
    val named: Named,
    val packageName: FqName,
    val qualifier: String?,
    val fake: Boolean
) {
    val provided = function !is IrConstructor

    val title = titled(named.fullName, named.declaration)

    val shortTitle = titled(named.shortName, named.declaration)
}

internal fun titled(name: String, declaration: IrDeclarationWithName): String {
    return if (declaration is IrSimpleFunction) "$name()" else name
}

@OptIn(UnsafeDuringIrConstructionAPI::class)
internal fun providerFunction(declaration: IrDeclarationWithName): IrSimpleFunction {
    return if (declaration is IrProperty) checkNotNull(declaration.getter) else declaration as IrSimpleFunction
}

@OptIn(UnsafeDuringIrConstructionAPI::class)
internal fun providerQualifiers(declaration: IrDeclarationWithName): List<String> {
    if (declaration is IrProperty) {
        return qualifiers(declaration, declaration.backingField, declaration.getter)
    }
    return qualifiers(declaration)
}

@OptIn(UnsafeDuringIrConstructionAPI::class)
internal fun providerError(declaration: IrDeclarationWithName): String? {
    val function = providerFunction(declaration)
    val name = titled(checkNotNull(declaration.fqNameWhenAvailable).asString(), declaration)
    val visibility = (declaration as IrDeclarationWithVisibility).visibility
    if (visibility != DescriptorVisibilities.PUBLIC && visibility != DescriptorVisibilities.INTERNAL) {
        return "@Dependency needs a public or internal declaration, $name is private."
    }
    if (function.isSuspend) {
        return "@Dependency does not support the suspend function $name."
    }
    if (function.parameters.any { it.kind == IrParameterKind.Context }) {
        return "@Dependency does not support the context parameter of $name."
    }
    if (function.parameters.any { it.kind != IrParameterKind.Regular }) {
        return "@Dependency does not support the extension $name."
    }
    if (function.typeParameters.isNotEmpty()) {
        return "@Dependency does not support the generic function $name."
    }
    function.parameters.firstOrNull { it.varargElementType != null }?.let {
        return "@Dependency does not support the vararg parameter ${it.name} of $name."
    }
    val type = function.returnType
    if (type.isMarkedNullable() && !type.hasAnnotation(FLEXIBLE_NULLABILITY)) {
        return "@Dependency needs a non-null return type, $name returns ${type.render()}."
    }
    if (type.isUnit() || type.isNothing()) {
        return "@Dependency needs a value to provide, $name returns ${type.render()}."
    }
    if (isLazy(type)) {
        return "@Dependency cannot provide Lazy<T>, $name returns it. Return the value itself and request Lazy<T>."
    }
    val owner = type.classOrNull?.owner
    if (owner != null && isViewModel(owner)) {
        return "@Dependency cannot provide a ViewModel, $name returns ${owner.fullName}. " +
            "The graph creates it for its screen."
    }
    if (owner?.kotlinFqName == SAVED_STATE_HANDLE) {
        return "@Dependency cannot provide SavedStateHandle, $name returns it. Take it in a ViewModel constructor."
    }
    val plain = plainClass(type) ?: return "@Dependency does not support the type of $name: ${type.render()}."
    if (isPlatform(plain) && providerQualifiers(declaration).isEmpty()) {
        return "@Dependency $name returns ${type.render()}, it needs a qualifier."
    }
    if (!plain.hasAnnotation(SINGLETON) || declaration.hasAnnotation(SINGLETON)) {
        return null
    }
    val returned = "@Dependency $name returns the @Singleton class ${plain.fullName}"
    if (declaration is IrSimpleFunction) {
        return "$returned, put @Singleton on the function."
    }
    if ((declaration as IrProperty).backingField == null) {
        return "$returned from a getter, use a @Singleton function instead."
    }
    return null
}

internal fun fileClass(file: IrFile): FqName {
    val renamed = file.getAnnotation(JVM_NAME)?.arguments?.get(0) as? IrConst
    val name = renamed?.value as String?
        ?: PackagePartClassUtils.getFilePartShortName(File(file.fileEntry.name).name)
    return file.packageFqName.child(Name.identifier(name))
}

@OptIn(UnsafeDuringIrConstructionAPI::class)
internal fun fileClass(function: IrFunction): FqName? {
    val parent = function.parent
    if (parent is IrFile) {
        return fileClass(parent)
    }
    if (function !is IrSimpleFunction) {
        return null
    }
    val declaration = function.correspondingPropertySymbol?.owner ?: function
    val klibFile = (declaration as? AbstractFir2IrLazyDeclaration<*>)?.fir?.klibSourceFile?.name
    if (klibFile != null) {
        val name = Name.identifier(PackagePartClassUtils.getFilePartShortName(klibFile))
        return function.getPackageFragment().packageFqName.child(name)
    }
    val container = function.containerSource ?: function.correspondingPropertySymbol?.owner?.containerSource
    val source = container as? JvmPackagePartSource ?: return null
    return (source.facadeClassName ?: source.className).fqNameForTopLevelClassMaybeWithDollars
}

internal fun isPlatform(type: IrClass): Boolean {
    val root = type.id.packageFqName.asString().substringBefore('.')
    return root == "kotlin" || root == "java" || root == "javax"
}
