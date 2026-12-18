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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import java.util.Calendar

/** Dekodirane slike ostaju u memoriji, pa se pri ponovnom otvaranju ne učitavaju ispočetka. */
private object BitmapCache {
    val lru = object : LruCache<String, ImageBitmap>(48 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4 / 1024
    }
}

/** Zadnje otvaranje feeda za koje su viđeni članci već maknuti s vrha. */
private var handledSession = 0L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedScreen(session: Long, onSettings: () -> Unit) {
    val ctx = LocalContext.current
    val glass = LocalGlass.current
    val repo = remember { FeedRepository(ctx) }
    val prefs = remember { Prefs(ctx) }
    var items by remember { mutableStateOf(repo.load()) }
    var refreshing by remember { mutableStateOf(false) }
    var loadingImages by remember { mutableStateOf(false) }
    var newReady by remember { mutableStateOf(false) }
    var weather by remember { mutableStateOf(prefs.weather) }
    var topic by rememberSaveable { mutableStateOf("") }
    val headerStyle = remember { prefs.headerStyle }
    val headerText = remember { prefs.headerText }
    val seenNow = remember { HashSet<String>() }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    fun refresh(auto: Boolean) {
        if (refreshing || loadingImages) return
        refreshing = true
        scope.launch {
            repo.markSeen(seenNow.toList())
            var applied = false
            // Automatsko osvježavanje ne mijenja popis pod prstom ako je čitanje već krenulo.
            fun canApply() = !auto || listState.firstVisibleItemIndex == 0
            try {
                repo.refresh {
                    withContext(Dispatchers.Main) {
                        if (applied || canApply()) {
                            val first = !applied
                            applied = true
                            items = repo.load()
                            weather = prefs.weather
                            refreshing = false
                            loadingImages = true
                            if (first) listState.scrollToItem(0)
                        }
                    }
                }
            } catch (_: Exception) {
            }
            if (applied || canApply()) {
                items = repo.load()
                weather = prefs.weather
            } else {
                newReady = true
            }
            FeedWidgetProvider.updateAll(ctx)
            refreshing = false
            loadingImages = false
        }
    }

    // Što je bilo na ekranu (barem do pola), pamti se kao viđeno.
    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            info.visibleItemsInfo
                .filter { it.offset + it.size / 2 <= info.viewportEndOffset }
                .map { it.key }
        }.collect { keys ->
            for (key in keys) {
                if (key is String && !key.startsWith("#")) seenNow += key
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose { repo.markSeen(seenNow.toList()) }
    }

    LaunchedEffect(session) {
        if (session != handledSession) {
            // Novo otvaranje: ono što si već vidio ide na kraj, počinje se od vrha.
            handledSession = session
            repo.markSeen(seenNow.toList())
            items = repo.demoteSeen()
            newReady = false
            listState.scrollToItem(0)
        }
        if (weather == null || System.currentTimeMillis() - (weather?.time ?: 0L) > 30 * 60_000L) {
            repo.refreshWeather()
            weather = prefs.weather
        }
        val stale = System.currentTimeMillis() - prefs.lastUpdate > 30 * 60_000L
        // Članci spremljeni starijom verzijom nemaju temu, pa ih treba dohvatiti ponovno.
        val oldFormat = items.any { it.topic.isEmpty() }
        if (items.isEmpty() || stale || oldFormat || prefs.dirty) refresh(auto = true)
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
            onRefresh = { refresh(auto = false) },
            modifier = Modifier
                .fillMaxSize()
                .padding(top = bars.calculateTopPadding()),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 4.dp, bottom = bars.calculateBottomPadding() + 24.dp),
            ) {
                item(key = "#header") { Header(onSettings, weather, prefs.city, headerStyle, headerText) }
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
                        loading = loadingImages,
                        hideLabel = sourceNames[item.sourceId],
                        onHide = { items = repo.hideSource(item.sourceId) },
                    )
                }
            }
            if (newReady) {
                Surface(
                    onClick = {
                        newReady = false
                        items = repo.load()
                        scope.launch { listState.scrollToItem(0) }
                    },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 10.dp),
                ) {
                    Text(
                        "Nove vijesti",
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}

private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 5..10 -> "Dobro jutro"
    in 11..17 -> "Dobar dan"
    else -> "Dobra večer"
}

@Composable
private fun Header(onSettings: () -> Unit, weather: WeatherNow?, city: String, style: Int, custom: String) {
    val ctx = LocalContext.current
    val today = TimeFmt.today()
    val temp = weather?.let { "${Weather.icon(it.code, it.isDay)} ${it.temp}°" }
    val sky = weather?.let { Weather.label(it.code) }?.ifEmpty { null }
    val openForecast = { Google.start(ctx, Google.query(ctx, "vrijeme $city")) }

    // 0 pozdrav, 1 datum, 2 vrijeme, 3 vlastiti tekst, 4 bez naslova
    val title: String? = when (style) {
        0 -> greeting()
        1 -> today
        2 -> if (temp != null) "$temp  $city" else city
        3 -> custom.ifBlank { "Danas" }
        else -> null
    }
    val subtitle: String? = when (style) {
        1 -> listOfNotNull(temp, sky, city).joinToString(" · ")
        2 -> listOfNotNull(sky, today).joinToString(" · ")
        4 -> null
        else -> today
    }
    // Vrijeme je već u naslovu ili podnaslovu, pa ne treba još i oznaka sa strane.
    val pill = style != 1 && style != 2

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (title != null) {
            Column(
                Modifier
                    .weight(1f)
                    .then(if (pill) Modifier else Modifier.clickable(onClick = openForecast)),
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (temp != null && pill) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f))
                    .clickable(onClick = openForecast)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    temp,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
        if (title == null) {
            // Bez naslova: datum sitno uz vrijeme, postavke desno.
            Text(
                today,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = if (temp != null) 12.dp else 0.dp),
            )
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
private fun ArticleCard(
    item: FeedItem,
    compact: Boolean,
    loading: Boolean,
    hideLabel: String?,
    onHide: () -> Unit,
) {
    val ctx = LocalContext.current
    val glass = LocalGlass.current
    val bitmap = rememberBitmap(item.imageFile, 1080)
    val placeholder = MaterialTheme.colorScheme.surfaceVariant
    val container = MaterialTheme.colorScheme.surfaceContainer.let { if (glass) it.copy(alpha = 0.62f) else it }
    // Dok slika stiže, kartica već drži njezino mjesto pa se popis ne pomiče.
    val pending = loading && item.imageFile == null && !item.imageTried && item.imageUrl != null
    val hasImage = item.imageFile != null || pending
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
        if (hasImage && !compact) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .background(placeholder),
            ) { FadeImage(bitmap) }
            TitleText(item.title, Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp))
        } else if (hasImage) {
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
