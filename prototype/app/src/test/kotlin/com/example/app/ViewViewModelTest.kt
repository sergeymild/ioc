package com.example.app

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.ListView
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import com.example.profile.PlayerView
import com.example.profile.TrackSource
import com.ioc.Inject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import kotlin.concurrent.thread

class FakeTrackSource : TrackSource {
    override fun track(): String {
        return "fake"
    }
}

class RowModel : ViewModel() {
    var cleared = 0

    init {
        created.add(this)
    }

    override fun onCleared() {
        cleared++
    }

    companion object {
        val created = mutableListOf<RowModel>()

        fun alive(): Int {
            return created.count { it.cleared == 0 }
        }
    }
}

open class RowView(context: Context) : View(context) {
    @Inject
    lateinit var model: RowModel

    var onAttach: () -> Unit = {}
    var onDetach: () -> Unit = {}

    val set: Boolean
        get() = ::model.isInitialized

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        onAttach()
    }

    override fun onDetachedFromWindow() {
        onDetach()
        super.onDetachedFromWindow()
    }
}

class RowParent(context: Context) : FrameLayout(context) {
    var onDetach: () -> Unit = {}

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        onDetach()
    }
}

abstract class BaseRowView(context: Context) : FrameLayout(context) {
    @Inject
    lateinit var model: RowModel
}

class ChildRowView(context: Context) : BaseRowView(context)

class TwoFieldsView(context: Context) : View(context) {
    @Inject
    lateinit var first: RowModel

    @Inject
    lateinit var second: RowModel
}

abstract class HookView(context: Context) : FrameLayout(context) {
    val failures = mutableListOf<String?>()

    init {
        hook()
    }

    abstract fun hook()
}

class EagerView : HookView {
    @Inject
    lateinit var model: RowModel

    constructor(context: Context) : super(context)

    constructor(context: Context, id: Int) : super(context) {
        this.id = id
    }

    init {
        read()
    }

    override fun hook() {
        read()
    }

    private fun read() {
        try {
            model
        } catch (e: IllegalStateException) {
            failures.add(e.message)
        }
    }
}

class AssignedView(context: Context) : HookView(context) {
    @Inject
    lateinit var model: RowModel

    override fun hook() {
        model = RowModel()
    }
}

private const val LEFT = android.R.id.text1
private const val RIGHT = android.R.id.text2
private const val ROW = android.R.id.icon

class RowsActivity : FragmentActivity() {
    lateinit var root: LinearLayout
    val rows = mutableListOf<RowView>()

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        content()
        setContentView(root)
    }

    override fun onDestroy() {
        if (isChangingConfigurations) {
            destroying()
        }
        super.onDestroy()
    }

    fun LinearLayout.row(id: Int = View.NO_ID, reads: Boolean = true): RowView {
        val row = RowView(context)
        row.id = id
        if (reads) {
            row.onAttach = { row.model }
        }
        rows.add(row)
        addView(row)
        return row
    }

    fun LinearLayout.group(id: Int): LinearLayout {
        val group = LinearLayout(context)
        group.id = id
        addView(group)
        return group
    }

    companion object {
        var content: RowsActivity.() -> Unit = {}
        var destroying: RowsActivity.() -> Unit = {}
    }
}

class RowFragment : Fragment() {
    override fun onCreateView(
        inflater: android.view.LayoutInflater,
        container: android.view.ViewGroup?,
        savedInstanceState: android.os.Bundle?
    ): View {
        val root = LinearLayout(requireContext())
        val row = RowView(requireContext())
        row.id = ROW
        row.onAttach = { row.model }
        root.addView(row)
        return root
    }
}

class RowAdapter(private val rows: MutableList<RowView>) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val row = RowView(parent.context)
        row.id = ROW
        row.onAttach = { row.model }
        row.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 50)
        if (parent.parent is ViewPager2) {
            row.layoutParams.height = ViewGroup.LayoutParams.MATCH_PARENT
        }
        rows.add(row)
        return object : RecyclerView.ViewHolder(row) {}
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
    }

    override fun getItemCount(): Int {
        return 1
    }
}

@RunWith(RobolectricTestRunner::class)
class ViewViewModelTest {
    @Before
    fun reset() {
        RowsActivity.content = {}
        RowsActivity.destroying = {}
        RowModel.created.clear()
    }

    private fun screen(content: RowsActivity.() -> Unit = {}): ActivityController<RowsActivity> {
        RowsActivity.content = content
        val controller = Robolectric.buildActivity(RowsActivity::class.java).setup()
        idle()
        return controller
    }

    private fun idle() {
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun <T> RowsActivity.build(block: RowsActivity.() -> T): T {
        val result = block()
        idle()
        return result
    }

    private fun remove(view: View) {
        (view.parent as android.view.ViewGroup).removeView(view)
        idle()
    }

    private fun ActivityController<RowsActivity>.rotate(): List<RowModel> {
        recreate()
        idle()
        return models()
    }

    private fun ActivityController<RowsActivity>.models(): List<RowModel> {
        return get().rows.map { it.model }
    }

    private fun close(controller: ActivityController<*>) {
        controller.pause().stop().destroy()
        idle()
    }

    @Test
    fun `gives equal views and the screen view models of their own`() {
        val controller = screen {
            root.row(LEFT)
            root.row(RIGHT)
        }
        val (first, second) = controller.get().rows

        assertNotSame(first.model, second.model)
        assertSame(first.model, first.model)
    }

    @Test
    fun `keeps the view models of views with ids when the activity is recreated`() {
        val controller = screen {
            root.row(LEFT)
            root.row(RIGHT)
        }
        val models = controller.models()

        val restored = controller.rotate()

        assertSame(models[0], restored[0])
        assertSame(models[1], restored[1])
        assertEquals(listOf(0, 0), models.map { it.cleared })
        close(controller)
        assertEquals(listOf(1, 1), models.map { it.cleared })
    }

    @Test
    fun `gives a view without id a new view model after recreation`() {
        val controller = screen { root.row() }
        val model = controller.models().single()

        val restored = controller.rotate().single()

        assertNotSame(model, restored)
        assertEquals(1, model.cleared)
        assertEquals(0, restored.cleared)
    }

    @Test
    fun `treats a generated id as no id`() {
        val id = View.generateViewId()
        val controller = screen { root.row(id) }
        val model = controller.models().single()

        val restored = controller.rotate().single()

        assertNotSame(model, restored)
        assertEquals(1, model.cleared)
    }

    @Test
    fun `keeps the view model under parents with generated ids without piling up`() {
        val controller = screen { root.group(View.generateViewId()).row(ROW) }
        val model = controller.models().single()

        repeat(4) { controller.rotate() }

        assertSame(model, controller.models().single())
        assertEquals(1, RowModel.alive())
    }

    @Test
    fun `clears a removed view and gives it a new view model when it is added back`() {
        val controller = screen {
            root.row(LEFT)
            root.row(RIGHT)
        }
        val root = controller.get().root
        val (first, second) = controller.get().rows
        val kept = first.model
        val model = second.model

        remove(second)

        assertEquals(1, model.cleared)
        assertEquals(0, kept.cleared)
        root.addView(second)
        assertNotSame(model, second.model)
        assertEquals(0, second.model.cleared)
        close(controller)
        assertEquals(1, model.cleared)
        assertEquals(1, kept.cleared)
    }

    @Test
    fun `does not pile up view models of a row that scrolls away and back`() {
        val controller = screen { root.row(ROW) }
        val root = controller.get().root
        val row = controller.get().rows.single()

        val models = List(5) {
            val model = row.model
            remove(row)
            root.addView(row)
            return@List model
        }

        assertEquals(5, models.distinct().size)
        assertEquals(List(5) { 1 }, models.map { it.cleared })
    }

    @Test
    fun `keeps the view model of a view moved to another container at once`() {
        val controller = screen {
            root.group(LEFT).row(ROW)
            root.group(RIGHT)
        }
        val row = controller.get().rows.single()
        val other = controller.get().root.findViewById<LinearLayout>(RIGHT)
        val model = row.model

        (row.parent as LinearLayout).removeView(row)
        other.addView(row)
        idle()

        assertSame(model, row.model)
        assertEquals(0, model.cleared)
        remove(row)
        assertEquals(1, model.cleared)
    }

    @Test
    fun `gives each container its own view model back after views swapped them`() {
        val controller = screen {
            root.group(LEFT).row(ROW)
            root.group(RIGHT).row(ROW)
        }
        val (first, second) = controller.get().rows
        val models = controller.models()
        val left = first.parent as LinearLayout
        val right = second.parent as LinearLayout

        left.removeView(first)
        right.removeView(second)
        left.addView(second)
        right.addView(first)
        idle()
        val restored = controller.rotate()

        assertSame(models[1], restored[0])
        assertSame(models[0], restored[1])
    }

    @Test
    fun `keeps apart equal ids under different parents`() {
        val controller = screen {
            root.group(LEFT).row(ROW)
            root.group(RIGHT).row(ROW)
        }
        val models = controller.models()
        assertNotSame(models[0], models[1])

        val restored = controller.rotate()

        assertSame(models[0], restored[0])
        assertSame(models[1], restored[1])
    }

    @Test
    fun `gives new view models to views that nothing tells apart`() {
        val controller = screen {
            root.row(ROW)
            root.row(ROW)
        }
        val models = controller.models()
        assertNotSame(models[0], models[1])

        val restored = controller.rotate()

        assertEquals(4, (models + restored).distinct().size)
        assertEquals(listOf(1, 1), models.map { it.cleared })
    }

    @Test
    fun `keeps nothing when an equal view has not read its field`() {
        val controller = screen {
            root.row(ROW, reads = false)
            root.row(ROW)
        }
        val model = controller.get().rows[1].model

        controller.recreate()
        idle()

        assertNotSame(model, controller.get().rows[0].model)
        assertEquals(1, model.cleared)
    }

    @Test
    fun `keeps the view model of a view that replaced an equal one at once`() {
        val controller = screen { root.row(ROW) }
        val old = controller.get().rows.single()
        val replaced = old.model
        controller.get().root.removeView(old)
        val model = controller.get().build { root.row(ROW) }.model
        RowsActivity.content = { root.row(ROW) }

        val restored = controller.rotate().single()

        assertSame(model, restored)
        assertEquals(1, replaced.cleared)
    }

    @Test
    fun `gives a kept view model to none of two views that appear after recreation`() {
        val controller = screen { root.row(ROW) }
        val model = controller.models().single()
        RowsActivity.content = {
            root.row(ROW)
            root.row(ROW)
        }

        val restored = controller.rotate()

        assertEquals(3, (restored + model).distinct().size)
        assertEquals(1, model.cleared)
    }

    @Test
    fun `clears a kept view model that no recreated view asks for`() {
        val controller = screen { root.row(ROW) }
        val model = controller.models().single()
        RowsActivity.content = {}

        controller.rotate()

        assertEquals(1, model.cleared)
    }

    @Test
    fun `keeps the view model for a view added by a message posted in onCreate`() {
        val controller = screen { root.row(ROW) }
        val model = controller.models().single()
        RowsActivity.content = { root.post { root.row(ROW) } }

        val restored = controller.rotate().single()

        assertSame(model, restored)
    }

    @Test
    fun `gives a new view model to a view added after the first layout`() {
        val controller = screen { root.row(ROW) }
        val model = controller.models().single()
        RowsActivity.content = {}
        controller.rotate()

        val late = controller.get().build { root.row(ROW) }.model

        assertNotSame(model, late)
        assertEquals(1, model.cleared)
    }

    @Test
    fun `does not pile up view models when the screen rotates again at once`() {
        val controller = screen { root.row(ROW) }
        RowsActivity.content = {}

        shadowOf(Looper.getMainLooper()).runPaused {
            controller.recreate()
            controller.recreate()
        }
        idle()

        assertEquals(0, RowModel.alive())
    }

    @Test
    fun `keeps one view model when the screen rotates again at once`() {
        val controller = screen { root.row(ROW) }
        val model = controller.models().single()
        RowsActivity.content = { root.row(ROW, reads = false) }

        shadowOf(Looper.getMainLooper()).runPaused {
            controller.recreate()
            controller.recreate()
        }
        idle()

        assertEquals(1, RowModel.alive())
        assertSame(model, controller.models().single())
    }

    @Test
    fun `never keeps a view in a RecyclerView`() {
        val controller = screen {
            val list = RecyclerView(this)
            list.id = LEFT
            list.layoutManager = LinearLayoutManager(this)
            list.adapter = RowAdapter(rows)
            root.addView(list)
        }
        val model = controller.models().single()

        val restored = controller.rotate().single()

        assertNotSame(model, restored)
        assertEquals(1, RowModel.alive())
    }

    @Test
    fun `never keeps a view in a ListView`() {
        val controller = screen {
            val list = ListView(this)
            list.id = LEFT
            list.adapter = object : ArrayAdapter<String>(this, 0, listOf("row")) {
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                    val row = RowView(parent.context)
                    row.id = ROW
                    row.minimumHeight = 50
                    row.onAttach = {
                        rows.clear()
                        rows.add(row)
                        row.model
                    }
                    return row
                }
            }
            root.addView(list)
        }
        val model = controller.models().single()

        val restored = controller.rotate().single()

        assertNotSame(model, restored)
    }

    @Test
    fun `does not pile up view models of ViewPager2 pages over rotations`() {
        val controller = screen {
            val pager = ViewPager2(this)
            pager.id = LEFT
            pager.adapter = RowAdapter(rows)
            root.addView(pager, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 100))
        }

        repeat(4) { controller.rotate() }

        assertEquals(1, controller.models().size)
        assertEquals(5, RowModel.created.size)
        assertEquals(1, RowModel.alive())
    }

    @Test
    fun `keeps the view model of a view in a fragment page of ViewPager2`() {
        val controller = screen {
            val pager = ViewPager2(this)
            pager.id = LEFT
            pager.adapter = object : FragmentStateAdapter(this) {
                override fun createFragment(position: Int): Fragment {
                    return RowFragment()
                }

                override fun getItemCount(): Int {
                    return 1
                }
            }
            root.addView(pager, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 100))
        }
        val model = RowModel.created.single()

        controller.rotate()

        assertEquals(listOf(model), RowModel.created)
        assertEquals(0, model.cleared)
    }

    @Test
    fun `gives two fields of one view the same view model`() {
        val root = screen().get().root
        val view = TwoFieldsView(root.context)
        root.addView(view)

        assertSame(view.first, view.second)
    }

    @Test
    fun `keeps the view model of a view that reads only on click`() {
        val controller = screen { root.row(ROW, reads = false) }
        val model = controller.models().single()

        val restored = controller.rotate().single()

        assertSame(model, restored)
        assertEquals(0, model.cleared)
    }

    @Test
    fun `keeps the view model through two rotations without a read between them`() {
        val controller = screen { root.row(ROW, reads = false) }
        val model = controller.models().single()

        controller.recreate()
        idle()
        val restored = controller.rotate().single()

        assertSame(model, restored)
        assertEquals(1, RowModel.created.size)
    }

    @Test
    fun `clears a claimed view model once when the view is removed without a read`() {
        val controller = screen { root.row(ROW, reads = false) }
        val model = controller.models().single()
        controller.recreate()
        idle()
        assertEquals(0, model.cleared)

        remove(controller.get().rows.single())
        close(controller)

        assertEquals(1, model.cleared)
        assertEquals(1, RowModel.created.size)
    }

    @Test
    fun `gives equal views that read only on click new view models`() {
        val controller = screen {
            root.row(ROW, reads = false)
            root.row(ROW, reads = false)
        }
        val models = controller.models()

        val restored = controller.rotate()

        assertEquals(4, (models + restored).distinct().size)
        assertEquals(listOf(1, 1), models.map { it.cleared })
    }

    @Test
    fun `puts nothing into a screen whose views never read`() {
        val controller = screen { root.row(ROW, reads = false) }

        controller.recreate()
        idle()

        assertEquals(emptyList<String>(), controller.get().viewModelStore.keys().filter { "ViewScreen" in it.toString() })
    }

    @Test
    fun `clears a view model first read by a detach listener`() {
        val controller = screen { root.row(ROW, reads = false) }
        val row = controller.get().rows.single()
        val read = mutableListOf<RowModel>()
        row.addOnAttachStateChangeListener(
            object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(view: View) {
                }

                override fun onViewDetachedFromWindow(view: View) {
                    read.add(row.model)
                }
            }
        )

        controller.recreate()
        idle()

        assertEquals(1, read.single().cleared)
    }

    @Test
    fun `lets a parent read a child that never read during detach`() {
        val read = mutableListOf<RowModel>()
        val controller = screen {
            val parent = RowParent(this)
            val child = RowView(this)
            parent.onDetach = { read.add(child.model) }
            parent.addView(child)
            root.addView(parent)
        }

        remove(controller.get().root.getChildAt(0))

        assertEquals(1, read.single().cleared)
    }

    @Test
    fun `refuses a read in a constructor and keeps one instance afterwards`() {
        val controller = screen()
        val view = EagerView(controller.get(), ROW)

        val model = "Cannot read the ViewModel com.example.app.RowModel of com.example.app.EagerView"
        val message = "$model, the view is not attached to a window. Read it in onAttachedToWindow or later."
        assertEquals(listOf(message, message), view.failures)
        controller.get().root.addView(view)
        assertSame(view.model, view.model)
        remove(view)
        assertEquals(1, RowModel.created.single().cleared)
    }

    @Test
    fun `keeps a view model assigned in the constructor of the base class`() {
        val view = AssignedView(screen().get())

        assertSame(RowModel.created.single(), view.model)
    }

    @Test
    fun `keeps the view model when a second field is first read during rotation`() {
        val controller = screen {
            val view = TwoFieldsView(this)
            view.id = ROW
            root.addView(view)
        }
        val view = controller.get().root.getChildAt(0) as TwoFieldsView
        val model = view.first
        view.addOnAttachStateChangeListener(
            object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(view: View) {
                }

                override fun onViewDetachedFromWindow(view: View) {
                    (view as TwoFieldsView).second
                }
            }
        )

        RowsActivity.content = {
            root.post {
                val restored = TwoFieldsView(this)
                restored.id = ROW
                root.addView(restored)
            }
        }
        controller.recreate()
        idle()

        assertSame(model, (controller.get().root.getChildAt(0) as TwoFieldsView).second)
        assertEquals(0, model.cleared)
    }

    private fun keepWindow() {
        RowsActivity.destroying = { findViewById<ViewGroup>(android.R.id.content).removeAllViews() }
    }

    private fun onThread(read: () -> RowModel): Result<RowModel> {
        var result: Result<RowModel>? = null
        thread { result = runCatching(read) }.join()
        return checkNotNull(result)
    }

    @Test
    fun `keeps the view model when the content is emptied before the views detach`() {
        val controller = screen { root.row(ROW) }
        val model = controller.models().single()
        keepWindow()

        val restored = controller.rotate().single()

        assertSame(model, restored)
        assertEquals(0, model.cleared)
    }

    @Test
    fun `keeps the view models of emptied content through two rotations at once`() {
        val controller = screen {
            root.group(LEFT).row(ROW)
            root.group(RIGHT).row(ROW)
        }
        val models = controller.models()
        keepWindow()

        shadowOf(Looper.getMainLooper()).runPaused {
            controller.recreate()
            controller.recreate()
        }
        idle()

        assertEquals(models, controller.models())
        assertEquals(2, RowModel.alive())
    }

    @Test
    fun `keeps nothing of equal views directly under an emptied parent`() {
        val controller = screen {
            root.row(ROW)
            root.row(ROW)
        }
        val models = controller.models()
        RowsActivity.destroying = { root.removeAllViews() }
        RowsActivity.content = { root.row(ROW) }

        val restored = controller.rotate().single()

        assertEquals(3, (models + restored).distinct().size)
        assertEquals(listOf(1, 1), models.map { it.cleared })
    }

    @Test
    fun `keeps nothing when an equal view under an emptied parent has not read`() {
        for (reads in listOf(0, 1)) {
            RowModel.created.clear()
            RowsActivity.destroying = {}
            RowsActivity.content = {}
            val controller = screen {
                root.row(ROW, reads = reads == 0)
                root.row(ROW, reads = reads == 1)
            }
            val model = controller.get().rows[reads].model
            RowsActivity.destroying = { root.removeAllViews() }
            RowsActivity.content = { root.row(ROW) }

            val restored = controller.rotate().single()

            assertNotSame(model, restored)
            assertEquals(1, model.cleared)
            close(controller)
        }
    }

    @Test
    fun `refuses a first read away from the main thread`() {
        val controller = screen { root.row(ROW, reads = false) }
        val row = controller.get().rows.single()

        val refused = onThread { row.model }
        val model = row.model
        val later = onThread { row.model }

        assertEquals(
            "The first read of the ViewModel com.example.app.RowModel of com.example.app.RowView " +
                "must be on the main thread.",
            refused.exceptionOrNull()?.message
        )
        assertSame(model, later.getOrNull())
        assertEquals(1, RowModel.created.size)
    }

    @Test
    fun `lets a detach listener read the view model during rotation`() {
        val controller = screen { root.row(ROW) }
        val row = controller.get().rows.single()
        val model = row.model
        val read = mutableListOf<RowModel>()
        row.addOnAttachStateChangeListener(
            object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(view: View) {
                }

                override fun onViewDetachedFromWindow(view: View) {
                    read.add(row.model)
                }
            }
        )

        val restored = controller.rotate().single()

        assertSame(model, read.single())
        assertSame(model, restored)
        assertEquals(0, model.cleared)
    }

    @Test
    fun `lets a parent read the view model of a detached child`() {
        val read = mutableListOf<RowModel>()
        val controller = screen {
            val parent = RowParent(this)
            parent.id = LEFT
            val child = RowView(this)
            child.id = ROW
            child.onAttach = { child.model }
            parent.onDetach = { read.add(child.model) }
            parent.addView(child)
            rows.add(child)
            root.addView(parent)
        }
        val model = controller.models().single()

        val restored = controller.rotate().single()
        remove(controller.get().root.getChildAt(0))

        assertEquals(listOf(model, model), read)
        assertSame(model, restored)
        assertEquals(1, model.cleared)
    }

    @Test
    fun `gives a view moved from a fragment to the activity a new view model`() {
        val controller = screen { root.group(LEFT) }
        val activity = controller.get()
        activity.supportFragmentManager.beginTransaction()
            .add(LEFT, RowFragment(), "row")
            .commitNow()
        idle()
        val fragment = checkNotNull(activity.supportFragmentManager.findFragmentByTag("row"))
        val row = (fragment.requireView() as LinearLayout).getChildAt(0) as RowView
        val model = row.model
        val read = mutableListOf<RowModel>()
        row.onAttach = { read.add(row.model) }

        (row.parent as LinearLayout).removeView(row)
        activity.root.addView(row)
        activity.supportFragmentManager.beginTransaction()
            .remove(fragment)
            .commitNow()
        idle()

        assertEquals(1, model.cleared)
        assertNotSame(model, read.single())
        assertSame(read.single(), row.model)
        assertEquals(0, row.model.cleared)
    }

    @Test
    fun `returns a view model assigned by hand`() {
        val controller = screen { root.row(ROW, reads = false) }
        val row = controller.get().rows.single()
        val model = RowModel()
        assertFalse(row.set)

        row.model = model

        assertTrue(row.set)
        assertSame(model, row.model)
        remove(row)
        assertSame(model, row.model)
        assertEquals(0, model.cleared)
    }

    @Test
    fun `is not initialized after the view left its window`() {
        val controller = screen { root.row(ROW) }
        val row = controller.get().rows.single()
        assertTrue(row.set)

        remove(row)

        assertFalse(row.set)
    }

    @Test
    fun `gives a read in onDetachedFromWindow the view model in use`() {
        val controller = screen {
            root.row(LEFT)
            root.row(RIGHT)
        }
        val (removed, closed) = controller.get().rows
        val models = listOf(removed.model, closed.model)
        val read = mutableListOf<RowModel>()
        removed.onDetach = { read.add(removed.model) }
        closed.onDetach = { read.add(closed.model) }

        remove(removed)
        close(controller)

        assertSame(models[0], read[0])
        assertSame(models[1], read[1])
        assertEquals(listOf(1, 1), models.map { it.cleared })
    }

    @Test
    fun `clears a view model first read in onDetachedFromWindow`() {
        val row = screen { root.row(ROW, reads = false) }.get().rows.single()
        val read = mutableListOf<RowModel>()
        row.onDetach = { read.add(row.model) }

        remove(row)

        assertEquals(1, read.single().cleared)
    }

    @Test
    fun `refuses to read the field of a view that is not attached`() {
        val controller = screen { root.row(ROW) }
        val fresh = RowView(controller.get())
        val removed = controller.get().rows.single()
        remove(removed)

        val failures = listOf(
            assertThrows(IllegalStateException::class.java) { fresh.model },
            assertThrows(IllegalStateException::class.java) { removed.model }
        )

        val model = "Cannot read the ViewModel com.example.app.RowModel of com.example.app.RowView"
        assertEquals(
            listOf(
                "$model, the view is not attached to a window. Read it in onAttachedToWindow or later.",
                "$model, the view has left its window and the ViewModel is cleared. " +
                    "Stop late callbacks in onDetachedFromWindow."
            ),
            failures.map { it.message }
        )
    }

    @Test
    fun `refuses a view outside any screen`() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val row = RowView(activity)
        activity.setContentView(row)
        idle()

        val failure = assertThrows(IllegalStateException::class.java) { row.model }

        assertEquals(
            "No ViewModelStoreOwner for the ViewModel com.example.app.RowModel of com.example.app.RowView. " +
                "Put the view into an activity or a fragment, or create it with the context of one.",
            failure.message
        )
    }

    @Test
    fun `takes the activity for a view in a dialog and clears it on dismiss`() {
        val controller = screen()
        val dialog = Dialog(controller.get())
        val row = RowView(dialog.context)
        dialog.setContentView(row)
        dialog.show()
        idle()
        val model = row.model

        dialog.dismiss()
        idle()

        assertEquals(1, model.cleared)
    }

    @Test
    fun `clears the view models with the screen when a view is never detached`() {
        val activity = screen { root.row(ROW) }.get()
        val model = activity.rows.single().model

        activity.viewModelStore.clear()

        assertEquals(1, model.cleared)
    }

    @Test
    fun `keeps the view model of a fragment view through rotation`() {
        val controller = screen { root.group(LEFT) }
        controller.get().supportFragmentManager.beginTransaction()
            .add(LEFT, RowFragment(), "row")
            .commitNow()
        idle()
        val model = RowModel.created.single()

        controller.rotate()

        val fragment = checkNotNull(controller.get().supportFragmentManager.findFragmentByTag("row"))
        assertSame(model, ((fragment.requireView() as LinearLayout).getChildAt(0) as RowView).model)
        assertEquals(1, RowModel.created.size)
    }

    @Test
    fun `clears the view model of a fragment view on the back stack`() {
        val activity = screen { root.group(LEFT) }.get()
        activity.supportFragmentManager.beginTransaction()
            .add(LEFT, RowFragment(), "row")
            .commitNow()
        val fragment = checkNotNull(activity.supportFragmentManager.findFragmentByTag("row"))
        val model = ((fragment.requireView() as LinearLayout).getChildAt(0) as RowView).model

        activity.supportFragmentManager.beginTransaction()
            .replace(LEFT, Fragment())
            .addToBackStack(null)
            .commit()
        idle()

        assertEquals(1, model.cleared)
        activity.supportFragmentManager.popBackStackImmediate()
        idle()
        val restored = ((fragment.requireView() as LinearLayout).getChildAt(0) as RowView).model
        assertNotSame(model, restored)
        assertEquals(0, restored.cleared)
    }

    @Test
    fun `fills the field of an abstract view`() {
        val root = screen().get().root
        val view = ChildRowView(root.context)
        root.addView(view)

        assertSame(view.model, view.model)
    }

    @Test
    fun `gives a view of a library module the fake of the test graph`() {
        val root = screen().get().root
        val view = PlayerView(root.context)
        root.addView(view)

        assertEquals("fake", view.model.track)
    }
}
