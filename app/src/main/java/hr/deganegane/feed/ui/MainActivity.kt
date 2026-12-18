package hr.deganegane.feed.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import hr.deganegane.feed.work.RefreshWorker
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Položaj ploče: -1 = skroz lijevo izvan ekrana, 0 = otvorena. */
class PanelState {
    var x by mutableFloatStateOf(-1f)
}

private class JobHolder {
    var job: Job? = null
}

/**
 * Prozor je proziran, pa se iza vidi početni zaslon. Sadržaj sam klizne slijeva
 * i prati prst pri zatvaranju, kao Discover ploča.
 */
class MainActivity : ComponentActivity() {
    private val panel = PanelState()
    private var enterTick by mutableIntStateOf(0)
    private var leftForChild = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        RefreshWorker.schedule(this)
        setContent {
            FeedTheme {
                App(panel, enterTick, onClosed = {
                    finish()
                    @Suppress("DEPRECATION")
                    overridePendingTransition(0, 0)
                })
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (leftForChild) {
            // Povratak iz članka ili pretraživanja: feed je već otvoren.
            leftForChild = false
            panel.x = 0f
        } else {
            panel.x = -1f
            enterTick++
        }
    }

    override fun startActivity(intent: Intent) {
        leftForChild = true
        super.startActivity(intent)
    }
}

@Composable
fun FeedTheme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val scheme = if (isSystemInDarkTheme()) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
private fun App(panel: PanelState, enterTick: Int, onClosed: () -> Unit) {
    var settings by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val holder = remember { JobHolder() }
    var widthPx by remember { mutableIntStateOf(1) }

    fun slide(target: Float, then: () -> Unit = {}) {
        holder.job?.cancel()
        holder.job = scope.launch {
            animate(
                initialValue = panel.x,
                targetValue = target,
                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
            ) { value, _ -> panel.x = value }
            then()
        }
    }

    LaunchedEffect(enterTick) {
        if (panel.x < 0f) slide(0f)
    }

    val drag = rememberDraggableState { dx ->
        holder.job?.cancel()
        panel.x = (panel.x + dx / widthPx).coerceIn(-1f, 0f)
    }

    BackHandler { slide(-1f, then = onClosed) }

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
            .drawBehind {
                drawRect(Color.Black.copy(alpha = 0.45f * (1f + panel.x).coerceIn(0f, 1f)))
            }
            .draggable(
                state = drag,
                orientation = Orientation.Horizontal,
                enabled = !settings,
                onDragStopped = { velocity ->
                    if (panel.x < -0.3f || velocity < -1500f) slide(-1f, then = onClosed) else slide(0f)
                },
            )
            .graphicsLayer { translationX = panel.x * size.width },
    ) {
        BackHandler(enabled = settings) { settings = false }
        if (settings) {
            SettingsScreen(onBack = { settings = false })
        } else {
            FeedScreen(onSettings = { settings = true })
        }
    }
}
