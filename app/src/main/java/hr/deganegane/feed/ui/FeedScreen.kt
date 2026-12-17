package hr.deganegane.feed.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import hr.deganegane.feed.R
import hr.deganegane.feed.data.Google
import hr.deganegane.feed.data.Weather
import hr.deganegane.feed.data.WeatherNow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import hr.deganegane.feed.data.FeedItem
import hr.deganegane.feed.data.FeedRepository
import hr.deganegane.feed.data.ImageUtil
import hr.deganegane.feed.data.Links
import hr.deganegane.feed.data.Prefs
import hr.deganegane.feed.data.TimeFmt
import hr.deganegane.feed.widget.FeedWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedScreen(onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val repo = remember { FeedRepository(ctx) }
    var items by remember { mutableStateOf(repo.load()) }
    var refreshing by remember { mutableStateOf(false) }
    val prefs = remember { Prefs(ctx) }
    var weather by remember { mutableStateOf(prefs.weather) }
    val scope = rememberCoroutineScope()

    fun refresh() {
        if (refreshing) return
        refreshing = true
        scope.launch {
            try {
                repo.refresh()
            } catch (_: Exception) {
            }
            items = repo.load()
            weather = prefs.weather
            FeedWidgetProvider.updateAll(ctx)
            refreshing = false
        }
    }

    LaunchedEffect(Unit) {
        if (weather == null || System.currentTimeMillis() - (weather?.time ?: 0L) > 30 * 60_000L) {
            repo.refreshWeather()
            weather = prefs.weather
        }
        if (items.isEmpty() || System.currentTimeMillis() - Prefs(ctx).lastUpdate > 30 * 60_000L) refresh()
    }

    val bars = WindowInsets.systemBars.asPaddingValues()
    Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxSize()) {
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = { refresh() },
        modifier = Modifier
            .fillMaxSize()
            .padding(top = bars.calculateTopPadding()),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp, top = 8.dp,
                bottom = bars.calculateBottomPadding() + 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Header(onSettings, weather) }
            item { SearchBar() }
            if (items.isEmpty() && !refreshing) {
                item {
                    Text(
                        "Nema vijesti. Povuci prema dolje za osvježavanje ili provjeri izvore u postavkama.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 32.dp),
                    )
                }
            }
            items(items, key = { it.link }) { ArticleCard(it) }
        }
    }
    }
}

@Composable
private fun Header(onSettings: () -> Unit, weather: WeatherNow?) {
    val ctx = LocalContext.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Za tebe", style = MaterialTheme.typography.headlineMedium)
            Text(
                TimeFmt.today(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (weather != null) {
            Column(
                horizontalAlignment = Alignment.End,
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { Google.start(ctx, Google.query(ctx, "vrijeme ${Prefs(ctx).city}")) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text(
                    "${Weather.icon(weather.code, weather.isDay)} ${weather.temp}°",
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    Weather.label(weather.code),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
        }
        FilledTonalIconButton(onClick = onSettings) {
            Icon(Icons.Filled.Settings, contentDescription = "Postavke")
        }
    }
}

@Composable
private fun SearchBar() {
    val ctx = LocalContext.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable { Google.start(ctx, Google.search(ctx)) }
            .padding(start = 18.dp, end = 4.dp),
    ) {
        Icon(Icons.Filled.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            "Pretraži",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 14.dp).weight(1f),
        )
        IconButton(onClick = { Google.start(ctx, Google.voice(ctx)) }) {
            Icon(
                painterResource(R.drawable.ic_mic),
                contentDescription = "Glasovno pretraživanje",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ArticleCard(item: FeedItem) {
    val ctx = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(initialValue = null, item.imageFile) {
        value = withContext(Dispatchers.IO) {
            item.imageFile?.let { ImageUtil.decode(it, 1080, rgb565 = false)?.asImageBitmap() }
        }
    }
    Card(
        onClick = { Links.open(ctx, item.link) },
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            if (item.imageFile != null) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(200.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    bitmap?.let {
                        Image(
                            bitmap = it,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp)) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "${item.source} · ${TimeFmt.ago(item.time)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
