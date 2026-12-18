package hr.deganegane.feed.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import hr.deganegane.feed.data.FeedRepository
import hr.deganegane.feed.data.Prefs
import hr.deganegane.feed.data.Presets
import hr.deganegane.feed.data.Source
import hr.deganegane.feed.data.Topics
import hr.deganegane.feed.data.Weather
import hr.deganegane.feed.widget.FeedWidgetProvider
import hr.deganegane.feed.work.RefreshWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(onBack: () -> Unit, glass: Boolean, onGlass: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var sources by remember { mutableStateOf(prefs.sources) }
    val statuses = remember { prefs.statuses() }
    var interval by remember { mutableIntStateOf(prefs.intervalMin) }
    var topic by remember { mutableStateOf("") }
    var topicEnglish by remember { mutableStateOf(false) }
    var rssName by remember { mutableStateOf("") }
    var rssUrl by remember { mutableStateOf("") }
    var city by remember { mutableStateOf(prefs.city) }
    var style by remember { mutableIntStateOf(prefs.widgetStyle) }
    var headerStyle by remember { mutableIntStateOf(prefs.headerStyle) }
    var headerText by remember { mutableStateOf(prefs.headerText) }
    var cityMsg by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun save(list: List<Source>) {
        sources = list
        prefs.sources = list
    }

    val groups = remember(sources) {
        val byTopic = sources.groupBy { it.topic.ifEmpty { Topics.MINE } }
        (Topics.order + byTopic.keys.filter { it !in Topics.order })
            .mapNotNull { name -> byTopic[name]?.let { name to it } }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Postavke") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Natrag")
                    }
                },
            )
        },
    ) { pad ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item(key = "#look") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Section("Izgled")
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        headlineContent = { Text("Staklena pozadina") },
                        supportingContent = {
                            Text("Iza feeda se nazire zamućeni početni zaslon. Ne radi uz štednju baterije.")
                        },
                        trailingContent = { Switch(checked = glass, onCheckedChange = onGlass) },
                    )
                    Text(
                        "Naslov feeda",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        listOf("Pozdrav", "Datum", "Vrijeme", "Vlastiti", "Bez naslova").forEachIndexed { i, label ->
                            FilterChip(
                                selected = headerStyle == i,
                                onClick = {
                                    headerStyle = i
                                    prefs.headerStyle = i
                                    FeedWidgetProvider.updateAll(ctx)
                                },
                                label = { Text(label) },
                            )
                        }
                    }
                    if (headerStyle == 3) {
                        OutlinedTextField(
                            value = headerText,
                            onValueChange = {
                                headerText = it
                                prefs.headerText = it
                            },
                            label = { Text("Tekst naslova") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Text(
                        "Widget",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Zaobljeno", "Prozirno", "Ravno").forEachIndexed { i, label ->
                            FilterChip(
                                selected = style == i,
                                onClick = {
                                    style = i
                                    prefs.widgetStyle = i
                                    FeedWidgetProvider.updateAll(ctx)
                                },
                                label = { Text(label) },
                            )
                        }
                    }
                }
            }

            item(key = "#sources") { Section("Izvori") }
            groups.forEach { (name, list) ->
                item(key = "#topic-$name") {
                    Text(
                        name,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
                items(list, key = { it.id }) { s ->
                    val status = statuses[s.id]
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        headlineContent = { Text(s.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = {
                            Text(
                                status ?: s.url,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (status?.startsWith("Greška") == true) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        },
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (s.custom) {
                                    IconButton(onClick = { save(sources.filter { it.id != s.id }) }) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Obriši")
                                    }
                                }
                                Switch(
                                    checked = s.enabled,
                                    onCheckedChange = { on ->
                                        save(sources.map { if (it.id == s.id) it.copy(enabled = on) else it })
                                    },
                                )
                            }
                        },
                    )
                }
            }

            item(key = "#add-topic") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Section("Dodaj Google News temu")
                    OutlinedTextField(
                        value = topic,
                        onValueChange = { topic = it },
                        label = { Text("npr. Pixel 11, Međimurje, lokalni LLM") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilterChip(
                            selected = !topicEnglish,
                            onClick = { topicEnglish = false },
                            label = { Text("Hrvatski") },
                        )
                        FilterChip(
                            selected = topicEnglish,
                            onClick = { topicEnglish = true },
                            label = { Text("Engleski") },
                        )
                        Button(
                            enabled = topic.isNotBlank(),
                            onClick = {
                                val query = topic.trim()
                                save(
                                    sources + Source(
                                        id = "gn-${System.currentTimeMillis()}",
                                        name = query,
                                        url = Presets.googleNews("$query when:7d", topicEnglish),
                                        custom = true,
                                        topic = Topics.MINE,
                                    ),
                                )
                                topic = ""
                            },
                        ) { Text("Dodaj") }
                    }
                }
            }

            item(key = "#add-rss") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Section("Dodaj RSS izvor")
                    OutlinedTextField(
                        value = rssName,
                        onValueChange = { rssName = it },
                        label = { Text("Naziv") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = rssUrl,
                        onValueChange = { rssUrl = it },
                        label = { Text("RSS adresa (https://…)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        enabled = rssUrl.trim().startsWith("http"),
                        onClick = {
                            val url = rssUrl.trim()
                            val name = rssName.trim().ifBlank { url.substringAfter("://").substringBefore("/") }
                            save(
                                sources + Source(
                                    id = "rss-${System.currentTimeMillis()}",
                                    name = name,
                                    url = url,
                                    custom = true,
                                    topic = Topics.MINE,
                                ),
                            )
                            rssName = ""
                            rssUrl = ""
                        },
                    ) { Text("Dodaj izvor") }
                }
            }

            item(key = "#weather") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Section("Vrijeme")
                    OutlinedTextField(
                        value = city,
                        onValueChange = {
                            city = it
                            cityMsg = null
                        },
                        label = { Text("Grad") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        enabled = city.isNotBlank(),
                        onClick = {
                            val query = city.trim()
                            scope.launch {
                                val found = withContext(Dispatchers.IO) {
                                    runCatching { Weather.geocode(query) }.getOrNull()
                                }
                                if (found == null) {
                                    cityMsg = "Grad nije pronađen"
                                } else {
                                    prefs.city = found.first
                                    prefs.lat = found.second
                                    prefs.lon = found.third
                                    city = found.first
                                    FeedRepository(ctx).refreshWeather()
                                    FeedWidgetProvider.updateAll(ctx)
                                    cityMsg = "Spremljeno: ${found.first}"
                                }
                            }
                        },
                    ) { Text("Spremi grad") }
                    cityMsg?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item(key = "#interval") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Section("Osvježavanje u pozadini")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(30, 60, 120, 240).forEach { minutes ->
                            FilterChip(
                                selected = interval == minutes,
                                onClick = {
                                    interval = minutes
                                    prefs.intervalMin = minutes
                                    RefreshWorker.schedule(ctx, replace = true)
                                },
                                label = { Text(if (minutes < 60) "$minutes min" else "${minutes / 60} h") },
                            )
                        }
                    }
                }
            }

            item(key = "#help") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Section("Preko cijelog ekrana (gesta)")
                    Text(
                        "1. Smart Launcher → Upravitelj stranica: ukloni stranicu s lijeve strane.\n" +
                            "2. Smart Launcher → Geste → povlačenje udesno → pokreni aplikaciju → Feed.\n" +
                            "Zatvaraš ga povlačenjem ulijevo ili gestom za natrag.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Section("Widget na lijevoj stranici")
                    Text(
                        "1. Dodaj novu početnu stranicu skroz lijevo.\n" +
                            "2. Dugo pritisni prazno mjesto → Widgeti → Feed.\n" +
                            "3. Razvuci widget preko cijele stranice.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 20.dp, bottom = 4.dp),
    )
}
