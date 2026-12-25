package com.ioc

import android.os.Build
import androidx.appcompat.app.AppCompatActivity
import android.os.Bundle
import com.download.media.views.speeddial.viewmodel.MainViewModel
import org.junit.Assert
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

class ViewModelActivity : AppCompatActivity() {
    @Inject
    lateinit var viewModel: MainViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ioc.inject(this)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.O_MR1])
class ViewModelActivityTest {

    @Test
    fun `view model survives activity recreation`() {
        val controller = Robolectric.buildActivity(ViewModelActivity::class.java).setup()
        val first = controller.get()
        val viewModel = first.viewModel

        controller.recreate()

        Assert.assertNotSame(first, controller.get())
        Assert.assertSame(viewModel, controller.get().viewModel)
    }
}
