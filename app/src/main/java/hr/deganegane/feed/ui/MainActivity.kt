package hr.deganegane.feed.ui

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import hr.deganegane.feed.data.Prefs
import hr.deganegane.feed.work.RefreshWorker
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.function.Consumer

/** Je li uključena poluprozirna pozadina (i podržava li je uređaj u ovom trenutku). */
val LocalGlass = compositionLocalOf { false }

class PanelState {
    /** Otvorenost: 0 = zatvoreno (mutno, prozirno), 1 = otvoreno (oštro). */
    var p by mutableFloatStateOf(0f)

    /** Pomak pri povlačenju ulijevo: 0 … -1 (širina ekrana). */
    var x by mutableFloatStateOf(0f)

    val open: Float get() = (p * (1f + x)).coerceIn(0f, 1f)
}

private class Jobs {
    var p: Job? = null
    var x: Job? = null
}

/**
 * Prozor je proziran, pa se iza vidi početni zaslon. Pri otvaranju se početni zaslon
 * zamuti, a feed se izoštri iz zamućenja; pri zatvaranju obrnuto.
 */
class MainActivity : ComponentActivity() {
    private val panel = PanelState()
    private var enterTick by mutableIntStateOf(0)
    private var session by mutableLongStateOf(0L)
    private var blurOk by mutableStateOf(false)
    private var leftForChild = false
    private val blurListener = Consumer<Boolean> { blurOk = it }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        RefreshWorker.schedule(this)
        val prefs = Prefs(this)
        setContent {
            var glassPref by remember { mutableStateOf(prefs.glass) }
            val glass = glassPref && blurOk
            val maxBlur = with(LocalDensity.current) { 30.dp.toPx() }

            // Zamućenje početnog zaslona iza prozora prati otvorenost.
            LaunchedEffect(blurOk, glass) {
                snapshotFlow { panel.open }.collect { open ->
                    val radius = when {
                        !blurOk -> 0
                        open >= 0.999f && !glass -> 0
                        else -> (open * maxBlur).toInt()
                    }
                    window.setBackgroundBlurRadius(radius)
                }
            }

            FeedTheme {
                CompositionLocalProvider(LocalGlass provides glass) {
                    App(
                        panel = panel,
                        enterTick = enterTick,
                        session = session,
                        glassPref = glassPref,
                        onGlass = {
                            glassPref = it
                            prefs.glass = it
                        },
                        onClosed = {
                            finish()
                            @Suppress("DEPRECATION")
                            overridePendingTransition(0, 0)
                        },
                    )
                }
            }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        blurOk = windowManager.isCrossWindowBlurEnabled
        windowManager.addCrossWindowBlurEnabledListener(blurListener)
    }

    override fun onDetachedFromWindow() {
        windowManager.removeCrossWindowBlurEnabledListener(blurListener)
        super.onDetachedFromWindow()
    }

    override fun onStart() {
        super.onStart()
        if (leftForChild) {
            // Povratak iz članka ili pretraživanja: feed je već otvoren.
            leftForChild = false
            panel.p = 1f
        } else {
            panel.p = 0f
            enterTick++
            session = SystemClock.elapsedRealtimeNanos()
        }
        panel.x = 0f
    }

    override fun onResume() {
        super.onResume()
        leftForChild = false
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
private fun App(
    panel: PanelState,
    enterTick: Int,
    session: Long,
    glassPref: Boolean,
    onGlass: (Boolean) -> Unit,
    onClosed: () -> Unit,
) {
    var settings by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val jobs = remember { Jobs() }
    var widthPx by remember { mutableIntStateOf(1) }
    val density = LocalDensity.current
    val shiftPx = with(density) { 40.dp.toPx() }
    val blurPx = with(density) { 22.dp.toPx() }

    fun animateOpen(target: Float, spec: AnimationSpec<Float>, then: () -> Unit = {}) {
        jobs.p?.cancel()
        jobs.p = scope.launch {
            animate(initialValue = panel.p, targetValue = target, animationSpec = spec) { value, _ ->
                panel.p = value
            }
            then()
        }
    }

    fun animateDrag(target: Float, spec: AnimationSpec<Float>, then: () -> Unit = {}) {
        jobs.x?.cancel()
        jobs.x = scope.launch {
            animate(initialValue = panel.x, targetValue = target, animationSpec = spec) { value, _ ->
                panel.x = value
            }
            then()
        }
    }

    LaunchedEffect(enterTick) {
        if (panel.p < 1f) {
            animateOpen(1f, spring(dampingRatio = 1f, stiffness = 220f, visibilityThreshold = 0.001f))
        }
    }

    val drag = rememberDraggableState { dx ->
        jobs.x?.cancel()
        panel.x = (panel.x + dx / widthPx).coerceIn(-1f, 0f)
    }

    BackHandler {
        animateOpen(0f, tween(durationMillis = 260, easing = FastOutLinearInEasing), then = onClosed)
    }

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
            .drawBehind { drawRect(Color.Black.copy(alpha = 0.28f * panel.open)) }
            .draggable(
                state = drag,
                orientation = Orientation.Horizontal,
                enabled = !settings,
                onDragStopped = { velocity ->
                    if (panel.x < -0.28f || velocity < -1400f) {
                        animateDrag(-1f, tween(durationMillis = 220, easing = LinearOutSlowInEasing), then = onClosed)
                    } else {
                        animateDrag(0f, spring(dampingRatio = 1f, stiffness = 400f, visibilityThreshold = 0.001f))
                    }
                },
            )
            .graphicsLayer {
                val open = panel.open
                val p = panel.p
                alpha = (open * 1.5f).coerceIn(0f, 1f)
                val scale = 0.94f + 0.06f * p
                scaleX = scale
                scaleY = scale
                translationX = panel.x * size.width - (1f - p) * shiftPx
                val radius = (1f - open) * blurPx
                renderEffect = if (radius > 0.5f) BlurEffect(radius, radius, TileMode.Decal) else null
            }
            .drawWithContent {
                drawContent()
                // Počinje tamnije pa se posvijetli kako se otvara.
                val dark = (1f - panel.open) * 0.35f
                if (dark > 0.004f) drawRect(Color.Black.copy(alpha = dark))
            },
    ) {
        BackHandler(enabled = settings) { settings = false }
        if (settings) {
            SettingsScreen(onBack = { settings = false }, glass = glassPref, onGlass = onGlass)
        } else {
            FeedScreen(session = session, onSettings = { settings = true })
        }
    }
}
