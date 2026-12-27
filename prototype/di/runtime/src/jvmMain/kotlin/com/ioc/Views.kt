package com.ioc

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.findViewTreeViewModelStoreOwner
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.recyclerview.widget.RecyclerView
import kotlin.reflect.KClass
import kotlin.reflect.cast

private val kept = mutableMapOf<Pair<ViewModelStore, String>, Kept>()

class ViewModelOfView<T : ViewModel>(
    private val view: View,
    private val type: KClass<T>,
    private val create: (Any) -> T
) : View.OnAttachStateChangeListener {
    private var scope: ViewScope? = null
        set(value) {
            field = value
            model = null
        }
    private var model: T? = null
    private var detaching = false

    private val name: String
        get() = "the ViewModel ${type.qualifiedName} of ${view.javaClass.name}"

    internal val isAlive: Boolean
        get() = scope?.let { it.view === view && type in it.models } == true

    init {
        view.addOnAttachStateChangeListener(this)
    }

    fun get(assigned: T?): T {
        if (assigned != null) {
            return assigned
        }
        if (detaching) {
            scope?.clearIfMoved(view)
        }
        val cached = model
        if (cached != null && scope?.view === view) {
            return cached
        }
        check(Looper.myLooper() == Looper.getMainLooper()) {
            "The first read of $name must be on the main thread."
        }
        val current = scope?.takeIf { it.view === view } ?: open().also { scope = it }
        return type.cast(current.models.getOrPut(type) { create(current) }).also { model = it }
    }

    override fun onViewAttachedToWindow(view: View) {
        detaching = false
        scope?.clearIfMoved(view)
        if (scope?.view !== view) {
            claim(view)?.let { scope = it }
        }
    }

    override fun onViewDetachedFromWindow(view: View) {
        detaching = true
        if (view.context.find<Activity>()?.isChangingConfigurations == true) {
            keptKey(view)?.let { keep(it, view, scope?.takeIf { current -> current.view === view }) }
        }
        Handler(Looper.getMainLooper()).post {
            detaching = false
            val left = scope?.takeIf { it.view === view && view.windowToken == null }
            if (left != null && kept.values.none { it.scope === left }) {
                left.clear()
            }
        }
    }

    private fun open(): ViewScope {
        check(view.windowToken != null || detaching && scope == null) {
            if (scope != null) {
                "Cannot read $name, the view has left its window and the ViewModel is cleared. " +
                    "Stop late callbacks in onDetachedFromWindow."
            } else {
                "Cannot read $name, the view is not attached to a window. Read it in onAttachedToWindow or later."
            }
        }
        val owner = checkNotNull(owner(view)) {
            "No ViewModelStoreOwner for $name. " +
                "Put the view into an activity or a fragment, or create it with the context of one."
        }
        val factory = viewModelFactory {
            addInitializer(ViewScreen::class) { ViewScreen() }
        }
        val screen = ViewModelProvider.create(owner, factory)[ViewScreen::class]
        return screen.scopes.find { it.view === view }
            ?: (if (detaching) null else claim(view))
            ?: ViewScope(screen, view, owner).also { screen.scopes.add(it) }
    }
}

fun isViewModelSet(assigned: Any?, holder: ViewModelOfView<*>?): Boolean {
    return assigned != null || holder?.isAlive == true
}

private val recyclerView: Class<*>? = try {
    RecyclerView::class.java
} catch (e: NoClassDefFoundError) {
    null
}

private fun claim(view: View): ViewScope? {
    if (kept.isEmpty()) {
        return null
    }
    val key = keptKey(view) ?: return null
    val scope = kept.remove(key)?.scope ?: return null
    scope.view = view
    scope.owner = view.findViewTreeViewModelStoreOwner()
    return scope
}

private fun keep(key: Pair<ViewModelStore, String>, view: View, scope: ViewScope?) {
    val previous = kept[key]
    val entry = when {
        previous == null || !previous.fresh -> Kept(view, scope)
        previous.view === view -> Kept(view, scope ?: previous.scope)
        else -> Kept(null, null)
    }
    if (previous?.fresh == false) {
        previous.scope?.clear()
    }
    kept[key] = entry
    val handler = Handler(Looper.getMainLooper())
    handler.post {
        entry.fresh = false
        handler.post {
            if (kept[key] === entry) {
                kept.remove(key)
                entry.scope?.clear()
            }
        }
    }
}

private fun owner(view: View): ViewModelStoreOwner? {
    return view.findViewTreeViewModelStoreOwner() ?: view.context.find<ViewModelStoreOwner>()
}

private fun keptKey(view: View): Pair<ViewModelStore, String>? {
    val owner = view.findViewTreeViewModelStoreOwner()
    if (owner == null || !hasResourceId(view)) {
        return null
    }
    val chain = chain(view, owner)
    if (chain.any { it is AdapterView<*> || recyclerView?.isInstance(it) == true }) {
        return null
    }
    val path = path(chain)
    val equals = chain.asSequence().flatMap(::tree).distinct().count {
        it.javaClass == view.javaClass &&
            it.findViewTreeViewModelStoreOwner() === owner &&
            path(chain(it, owner)) == path
    }
    return (owner.viewModelStore to path).takeIf { equals == 1 }
}

private fun chain(view: View, owner: ViewModelStoreOwner): List<View> {
    return generateSequence(view) { it.parent as? View }
        .takeWhile { it.findViewTreeViewModelStoreOwner() === owner }
        .toList()
}

private fun path(chain: List<View>): String {
    val ids = chain.filter(::hasResourceId).joinToString("/") { it.id.toString() }
    return "${chain.first().javaClass.name}:$ids"
}

private fun hasResourceId(view: View): Boolean {
    return view.id != View.NO_ID && view.id ushr 24 != 0
}

private fun tree(view: View): Sequence<View> {
    val group = view as? ViewGroup ?: return sequenceOf(view)
    return sequenceOf(view) + (0 until group.childCount).asSequence().flatMap { tree(group.getChildAt(it)) }
}

internal inline fun <reified T> Context.find(): T? {
    return generateSequence(this) { (it as? ContextWrapper)?.baseContext }
        .filterIsInstance<T>()
        .firstOrNull()
}

private class Kept(
    val view: View?,
    val scope: ViewScope?
) {
    var fresh = true
}

private class ViewScreen : ViewModel() {
    val scopes = mutableSetOf<ViewScope>()

    override fun onCleared() {
        scopes.forEach { it.viewModelStore.clear() }
    }
}

private class ViewScope(
    private val screen: ViewScreen,
    var view: View?,
    var owner: ViewModelStoreOwner?
) : ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
    val models = mutableMapOf<KClass<*>, ViewModel>()

    fun clearIfMoved(current: View) {
        if (view === current && current.windowToken != null && owner(current) !== owner) {
            clear()
        }
    }

    fun clear() {
        view = null
        owner = null
        screen.scopes.remove(this)
        viewModelStore.clear()
    }
}
