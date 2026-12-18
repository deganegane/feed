package hr.deganegane.feed.ui

import android.content.Context
import android.content.Intent
import android.util.LruCache
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hr.deganegane.feed.R
import hr.deganegane.feed.data.FeedItem
import hr.deganegane.feed.data.FeedRepository
import hr.deganegane.feed.data.Google
import hr.deganegane.feed.data.ImageUtil
import hr.deganegane.feed.data.Links
import hr.deganegane.feed.data.Prefs
import hr.deganegane.feed.data.TimeFmt
import hr.deganegane.feed.data.Topics
import hr.deganegane.feed.data.Weather
import hr.deganegane.feed.data.WeatherNow
import hr.deganegane.feed.widget.FeedWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Dekodirane slike ostaju u memoriji, pa se pri ponovnom otvaranju ne učitavaju ispočetka. */
private object BitmapCache {
    val lru = object : LruCache<String, ImageBitmap>(48 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4 / 1024
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedScreen(onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val glass = LocalGlass.current
    val repo = remember { FeedRepository(ctx) }
    val prefs = remember { Prefs(ctx) }
    var items by remember { mutableStateOf(repo.load()) }
    var refreshing by remember { mutableStateOf(false) }
    var weather by remember { mutableStateOf(prefs.weather) }
    var topic by rememberSaveable { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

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
        val stale = System.currentTimeMillis() - prefs.lastUpdate > 30 * 60_000L
        // Članci spremljeni starijom verzijom nemaju temu, pa ih treba dohvatiti ponovno.
        val oldFormat = items.any { it.topic.isEmpty() }
        if (items.isEmpty() || stale || oldFormat || prefs.dirty) refresh()
    }

    val topics = remember(items) {
        val present = items.map { it.topic }.filter { it.isNotEmpty() }.toSet()
        Topics.order.filter { it in present } + present.filter { it !in Topics.order }
    }
    val sourceNames = remember(items) { prefs.sources.associate { it.id to it.name } }
    val shown = remember(items, topic, topics) {
        if (topic.isEmpty() || topic !in topics) items else items.filter { it.topic == topic }
    }

    val bars = WindowInsets.systemBars.asPaddingValues()
    val background = MaterialTheme.colorScheme.surface.let { if (glass) it.copy(alpha = 0.78f) else it }
    Surface(
        color = background,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxSize(),
    ) {
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = { refresh() },
            modifier = Modifier
                .fillMaxSize()
                .padding(top = bars.calculateTopPadding()),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 4.dp, bottom = bars.calculateBottomPadding() + 24.dp),
            ) {
                item(key = "#header") { Header(onSettings, weather, prefs.city) }
                item(key = "#search") { SearchBar() }
                if (topics.size > 1) {
                    item(key = "#topics") {
                        TopicChips(topics, if (topic in topics) topic else "") {
                            topic = it
                            scope.launch { listState.scrollToItem(0) }
                        }
                    }
                }
                if (shown.isEmpty() && !refreshing) {
                    item(key = "#empty") {
                        Text(
                            "Nema vijesti. Povuci prema dolje za osvježavanje ili provjeri izvore u postavkama.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 32.dp),
                        )
                    }
                }
                itemsIndexed(shown, key = { _, item -> item.link }) { index, item ->
                    ArticleCard(
                        item = item,
                        compact = index % 4 == 3,
                        hideLabel = sourceNames[item.sourceId],
                        onHide = { items = repo.hideSource(item.sourceId) },
                    )
                }
            }
        }
    }
}

@Composable
private fun Header(onSettings: () -> Unit, weather: WeatherNow?, city: String) {
    val ctx = LocalContext.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Za tebe", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Medium)
            Text(
                TimeFmt.today(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (weather != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f))
                    .clickable { Google.start(ctx, Google.query(ctx, "vrijeme $city")) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    "${Weather.icon(weather.code, weather.isDay)} ${weather.temp}°",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
        IconButton(onClick = onSettings) {
            Icon(
                Icons.Filled.Settings,
                contentDescription = "Postavke",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SearchBar() {
    val ctx = LocalContext.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(horizontal = 12.dp)
            .fillMaxWidth()
            .height(54.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable { Google.start(ctx, Google.search(ctx)) }
            .padding(start = 18.dp, end = 4.dp),
    ) {
        Icon(Icons.Filled.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            "Pretraži",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(start = 14.dp)
                .weight(1f),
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TopicChips(topics: List<String>, selected: String, onSelect: (String) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp, bottom = 4.dp),
    ) {
        item(key = "#all") {
            FilterChip(selected = selected.isEmpty(), onClick = { onSelect("") }, label = { Text("Sve") })
        }
        items(topics, key = { it }) { t ->
            FilterChip(selected = selected == t, onClick = { onSelect(t) }, label = { Text(t) })
        }
    }
}

@Composable
private fun rememberBitmap(path: String?, width: Int): ImageBitmap? {
    val key = if (path == null) null else "$path@$width"
    val state = produceState(initialValue = key?.let { BitmapCache.lru.get(it) }, key) {
        val cached = key?.let { BitmapCache.lru.get(it) }
        value = cached
        if (path != null && key != null && cached == null) {
            val loaded = withContext(Dispatchers.IO) {
                ImageUtil.decode(path, width, rgb565 = false)?.asImageBitmap()
            }
            if (loaded != null) BitmapCache.lru.put(key, loaded)
            value = loaded
        }
    }
    return state.value
}

@Composable
private fun FadeImage(bitmap: ImageBitmap?) {
    val alpha by animateFloatAsState(
        targetValue = if (bitmap != null) 1f else 0f,
        animationSpec = tween(220),
        label = "image",
    )
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { this.alpha = alpha },
        )
    }
}

@Composable
private fun TitleText(text: String, modifier: Modifier = Modifier, maxLines: Int = 3) {
    Text(
        text,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        fontWeight = FontWeight.Medium,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

@Composable
private fun ArticleCard(item: FeedItem, compact: Boolean, hideLabel: String?, onHide: () -> Unit) {
    val ctx = LocalContext.current
    val glass = LocalGlass.current
    val bitmap = rememberBitmap(item.imageFile, 1080)
    val placeholder = MaterialTheme.colorScheme.surfaceVariant
    val container = MaterialTheme.colorScheme.surfaceContainer.let { if (glass) it.copy(alpha = 0.62f) else it }
    Card(
        onClick = { Links.open(ctx, item.link) },
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = container,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        if (item.imageFile != null && !compact) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(placeholder),
            ) { FadeImage(bitmap) }
            TitleText(item.title, Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp))
        } else if (item.imageFile != null) {
            Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)) {
                TitleText(
                    item.title,
                    Modifier
                        .weight(1f)
                        .padding(end = 14.dp),
                    maxLines = 4,
                )
                Box(
                    Modifier
                        .size(96.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(placeholder),
                ) { FadeImage(bitmap) }
            }
        } else {
            TitleText(item.title, Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp), maxLines = 4)
        }
        SourceRow(item, hideLabel, onHide)
    }
}

@Composable
private fun SourceRow(item: FeedItem, hideLabel: String?, onHide: () -> Unit) {
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val icon = rememberBitmap(item.icon, 64)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(if (icon != null) Color.White else MaterialTheme.colorScheme.secondaryContainer),
        ) {
            if (icon != null) {
                Image(bitmap = icon, contentDescription = null, modifier = Modifier.fillMaxSize())
            } else {
                Text(
                    item.source.take(1).uppercase(),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
        Text(
            "${item.source} · ${TimeFmt.ago(item.time)}",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(start = 8.dp),
        )
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(
                    Icons.Filled.MoreVert,
                    contentDescription = "Više",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("Podijeli") },
                    leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                    onClick = {
                        menu = false
                        share(ctx, item)
                    },
                )
                if (hideLabel != null) {
                    DropdownMenuItem(
                        text = { Text("Ne prikazuj: $hideLabel") },
                        onClick = {
                            menu = false
                            onHide()
                        },
                    )
                }
            }
        }
    }
}

private fun share(ctx: Context, item: FeedItem) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, "${item.title}\n${item.link}")
    try {
        ctx.startActivity(Intent.createChooser(send, null))
    } catch (_: Exception) {
    }
}
