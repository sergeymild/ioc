package com.example.app

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeContent
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

fun ComponentActivity.showExample(name: String, result: @Composable () -> Unit) {
    val view = section(R.id.example_result) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            result()
        }
    }
    showExample(name, view)
}

fun ComponentActivity.showExample(name: String, result: View, title: String? = null) {
    val example = examples.first { it.name == name }
    enableEdgeToEdge()
    val column = LinearLayout(this)
    column.orientation = LinearLayout.VERTICAL
    column.addView(section(R.id.example_look) { LookAt(example) })
    column.addView(card(result))
    column.addView(section(R.id.example_sources) { Sources(example) })
    val scroll = ScrollView(this)
    scroll.id = R.id.example_scroll
    scroll.clipToPadding = false
    scroll.addView(column)
    ViewCompat.setOnApplyWindowInsetsListener(scroll) { view, insets ->
        val bars = insets.getInsets(
            WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
        )
        view.setPadding(bars.left, 0, bars.right, bars.bottom)
        return@setOnApplyWindowInsetsListener WindowInsetsCompat.CONSUMED
    }
    val frame = LinearLayout(this)
    frame.orientation = LinearLayout.VERTICAL
    frame.setBackgroundColor(catalogColors.background.toArgb())
    frame.addView(section(R.id.example_bar) { ExampleBar(name, title ?: example.title, ::finish) })
    frame.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
    setContentView(frame)
}

fun Context.button(id: Int, text: String, onPress: () -> Unit): Button {
    val button = Button(this)
    button.id = id
    button.text = text
    button.layoutParams = wrapContent()
    button.setOnClickListener {
        onPress()
    }
    return button
}

fun wrapContent(): ViewGroup.LayoutParams {
    return ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
}

@OptIn(ExperimentalComposeUiApi::class)
fun Context.section(id: Int, content: @Composable () -> Unit): ComposeView {
    val view = ComposeView(this)
    view.id = id
    view.setContent {
        CatalogTheme {
            Surface(
                modifier = Modifier.semantics { testTagsAsResourceId = true },
                color = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onBackground,
                content = content
            )
        }
    }
    return view
}

@Composable
fun NestedScreen(height: Dp = 360.dp, content: @Composable () -> Unit) {
    Box(
        Modifier
            .height(height)
            .consumeWindowInsets(WindowInsets.safeContent)
    ) {
        content()
    }
}

private fun Context.card(result: View): View {
    val card = FrameLayout(this)
    val density = resources.displayMetrics.density
    val space = (16 * density).toInt()
    val background = GradientDrawable()
    background.setColor(catalogColors.surfaceContainer.toArgb())
    background.cornerRadius = 16 * density
    card.background = background
    card.setPadding(space, space, space, space)
    card.addView(result)
    val params = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT,
        LinearLayout.LayoutParams.WRAP_CONTENT
    )
    params.setMargins(space, 0, space, 0)
    card.layoutParams = params
    return card
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExampleBar(name: String, title: String, onBackPress: () -> Unit) {
    TopAppBar(
        title = { Text(title) },
        navigationIcon = {
            IconButton(onClick = onBackPress, modifier = Modifier.testTag("example.$name.back")) {
                Icon(painterResource(R.drawable.ic_back), contentDescription = "Back")
            }
        }
    )
}

@Composable
private fun LookAt(example: Example) {
    Column(Modifier.padding(16.dp), Arrangement.spacedBy(4.dp)) {
        Heading("What to look at")
        Text(example.look, Modifier.testTag("example.${example.name}.look"))
    }
}

@Composable
private fun Sources(example: Example) {
    val context = LocalContext.current
    val assets = remember { ExampleAssets(context.assets, example) }
    Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
        val own = events.filter { event -> example.events.any(event::contains) }
        if (own.isNotEmpty()) {
            Heading("Events")
            Text(own.joinToString("\n"), Modifier.testTag("example.${example.name}.events"))
        }
        Heading("Code")
        Files(assets.code, "example.${example.name}.code")
        Heading("Generated")
        Files(assets.generated, "example.${example.name}.generated")
    }
}

@Composable
private fun Heading(text: String) {
    Text(
        text,
        modifier = Modifier.semantics { heading() },
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.titleMedium
    )
}

@Composable
private fun Files(files: List<SourceFile>, tag: String) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        files.forEachIndexed { index, file ->
            FilterChip(
                selected = index == selected,
                onClick = { selected = index },
                label = { Text(file.path) },
                modifier = Modifier.testTag("$tag.$index")
            )
        }
    }
    SelectionContainer {
        Text(
            files[selected].text,
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.medium)
                .horizontalScroll(rememberScrollState())
                .padding(12.dp)
                .testTag(tag),
            fontFamily = FontFamily.Monospace,
            softWrap = false,
            style = MaterialTheme.typography.bodySmall
        )
    }
}
