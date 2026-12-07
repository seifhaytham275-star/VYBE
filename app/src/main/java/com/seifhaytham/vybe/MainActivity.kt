package com.seifhaytham275.vybe

import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder

private val Bg = Color(0xFF090A12)
private val SurfaceDark = Color(0xFF171827)
private val SurfaceAlt = Color(0xFF22243A)
private val Purple = Color(0xFF9B7BFF)
private val TextMain = Color(0xFFF7F5FF)
private val TextMuted = Color(0xFF9CA2B8)

private data class MusicTrack(
    val title: String,
    val artist: String,
    val uri: Uri? = null,
    val videoId: String? = null
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { VybeApp(intent?.data) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        setContent { VybeApp(intent.data) }
    }
}

@Composable
private fun VybeApp(incomingUri: Uri? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("vybe_settings", 0) }
    var selectedTab by remember { mutableStateOf(if (incomingUri?.host == "search") "Search" else if (incomingUri?.host == "library") "Library" else if (incomingUri?.host == "insights") "Insights" else "Home") }
    var tracks by remember { mutableStateOf(listOf<MusicTrack>()) }
    var currentTrack by remember { mutableStateOf<MusicTrack?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var searchText by remember { mutableStateOf(incomingUri?.getQueryParameter("q") ?: "") }
    var apiKey by remember { mutableStateOf(prefs.getString("youtube_api_key", "") ?: "") }
    var jarvisEndpoint by remember { mutableStateOf(prefs.getString("jarvis_endpoint", "") ?: "") }
    var showSettings by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf(listOf<MusicTrack>()) }
    var isSearching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf("") }
    var activeVideo by remember { mutableStateOf(if (incomingUri?.host == "play") incomingUri.getQueryParameter("id") else null) }
    var playCount by remember { mutableIntStateOf(prefs.getInt("play_count", 0)) }
    var history by remember { mutableStateOf(prefs.getString("history", "")?.lines()?.filter { it.contains("|") } ?: emptyList()) }

    fun recordTrack(track: MusicTrack) {
        val entry = "${track.title.replace("|", " ")}|${track.artist.replace("|", " ")}"
        val updated = (history + entry).takeLast(200)
        history = updated
        prefs.edit().putString("history", updated.joinToString("\n")).apply()
    }

    LaunchedEffect(incomingUri, apiKey) {
        if (incomingUri?.host == "search" && searchText.isNotBlank() && apiKey.isNotBlank()) {
            isSearching = true
            searchError = ""
            val result = withContext(Dispatchers.IO) { searchYouTube(searchText, apiKey) }
            searchResults = result.first
            searchError = result.second
            isSearching = false
        }
    }

    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val added = uris.map { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            MusicTrack(
                title = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "Local audio",
                artist = "On this device",
                uri = uri
            )
        }
        tracks = (tracks + added).distinctBy { it.uri }
    }

    MaterialTheme(colorScheme = darkColorScheme(
        primary = Purple,
        secondary = Color(0xFF63D8C5),
        background = Bg,
        surface = SurfaceDark,
        onPrimary = Bg,
        onBackground = TextMain,
        onSurface = TextMain
    )) {
        Box(Modifier.fillMaxSize().background(Bg)) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 17.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("VYBE", color = TextMain, fontSize = 28.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp)
                        Text("MUSIC WITHOUT LIMITS", color = TextMuted, fontSize = 9.sp, letterSpacing = 2.sp)
                    }
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings", tint = TextMain)
                    }
                }

                when (selectedTab) {
                    "Home" -> HomeTab(
                        trackCount = tracks.size,
                        playCount = playCount,
                        onSearch = { selectedTab = "Search" },
                        onImport = { audioPicker.launch(arrayOf("audio/*")) }
                    )
                    "Search" -> SearchTab(
                        query = searchText,
                        onQueryChange = { searchText = it },
                        results = searchResults,
                        isSearching = isSearching,
                        error = searchError,
                        hasKey = apiKey.isNotBlank(),
                        onSearch = {
                            if (searchText.isBlank()) {
                                searchError = "Enter a song or artist."
                            } else if (apiKey.isBlank()) {
                                searchError = "Add your YouTube Data API key in Settings."
                            } else {
                                isSearching = true
                                searchError = ""
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) { searchYouTube(searchText, apiKey) }
                                    searchResults = result.first
                                    searchError = result.second
                                    isSearching = false
                                }
                            }
                        },
                        onPlay = { track ->
                            currentTrack = track
                            activeVideo = track.videoId
                            recordTrack(track)
                            playCount += 1
                            prefs.edit().putInt("play_count", playCount).apply()
                        }
                    )
                    "Library" -> LibraryTab(
                        tracks = tracks,
                        onImport = { audioPicker.launch(arrayOf("audio/*")) },
                        onPlay = { track ->
                            runCatching { player?.release() }
                            currentTrack = track
                            activeVideo = null
                            recordTrack(track)
                            track.uri?.let { uri ->
                                runCatching {
                                    player = MediaPlayer().apply {
                                        setDataSource(context, uri)
                                        setOnCompletionListener { it.release(); player = null }
                                        prepare()
                                        start()
                                    }
                                }.onFailure { searchError = "This audio file could not be played." }
                            }
                            playCount += 1
                            prefs.edit().putInt("play_count", playCount).apply()
                        }
                    )
                    else -> InsightsTab(playCount, tracks.size, jarvisEndpoint, history) { sendJarvisInsights(context, playCount, history) }
                }

                Spacer(Modifier.weight(1f))
                currentTrack?.let { track ->
                    MiniPlayer(track, onClose = {
                        runCatching { player?.release() }
                        player = null
                        currentTrack = null
                        activeVideo = null
                    })
                }
                NavigationBar(containerColor = SurfaceDark) {
                    listOf("Home", "Search", "Library", "Insights").forEach { tab ->
                        NavigationBarItem(
                            selected = selectedTab == tab,
                            onClick = { selectedTab = tab },
                            icon = {
                                Icon(
                                    when (tab) {
                                        "Home" -> Icons.Default.Home
                                        "Search" -> Icons.Default.Search
                                        "Library" -> Icons.Default.LibraryMusic
                                        else -> Icons.Default.GraphicEq
                                    },
                                    contentDescription = tab
                                )
                            },
                            label = { Text(tab) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Purple,
                                selectedTextColor = Purple,
                                indicatorColor = SurfaceAlt,
                                unselectedTextColor = TextMuted
                            )
                        )
                    }
                }
            }

            activeVideo?.let { videoId ->
                YouTubePlayerOverlay(videoId, onClose = { activeVideo = null })
            }
        }
    }

    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            containerColor = SurfaceDark,
            title = { Text("VYBE Settings", color = TextMain) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("YouTube Data API v3 key", color = TextMuted)
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        singleLine = true,
                        placeholder = { Text("Paste your API key") }
                    )
                    Text("J.A.R.V.I.S. MARK VI endpoint", color = TextMuted)
                    OutlinedTextField(
                        value = jarvisEndpoint,
                        onValueChange = { jarvisEndpoint = it },
                        singleLine = true,
                        placeholder = { Text("https://your-jarvis-api") }
                    )
                    Text(
                        "Restrict your API key in Google Cloud. YouTube playback stays inside the official player; VYBE does not extract or download YouTube audio.",
                        color = TextMuted,
                        fontSize = 11.sp
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    prefs.edit()
                        .putString("youtube_api_key", apiKey.trim())
                        .putString("jarvis_endpoint", jarvisEndpoint.trim())
                        .apply()
                    showSettings = false
                }) { Text("Save", color = Purple) }
            },
            dismissButton = {
                TextButton(onClick = { showSettings = false }) { Text("Cancel", color = TextMuted) }
            }
        )
    }
}

@Composable
private fun HomeTab(trackCount: Int, playCount: Int, onSearch: () -> Unit, onImport: () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(17.dp)
    ) {
        item {
            Box(
                Modifier.fillMaxWidth()
                    .background(
                        Brush.linearGradient(listOf(Color(0xFF432C79), Color(0xFF1B1D38), Color(0xFF174A50))),
                        RoundedCornerShape(26.dp)
                    )
                    .padding(22.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("YOUR SOUND. YOUR SPACE.", color = Color(0xFFD9CEFF), fontSize = 10.sp, letterSpacing = 2.sp)
                    Text("Find your\nnext vibe.", color = TextMain, fontSize = 33.sp, fontWeight = FontWeight.Bold, lineHeight = 37.sp)
                    Text("One place for the music you love.", color = Color(0xFFD3CDE3))
                    Button(onClick = onSearch, colors = ButtonDefaults.buttonColors(containerColor = Purple)) {
                        Text("Explore music")
                    }
                }
            }
        }
        item { Text("YOUR SPACE", color = TextMuted, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricCard("LOCAL TRACKS", trackCount.toString(), Modifier.weight(1f))
                MetricCard("PLAY SESSIONS", playCount.toString(), Modifier.weight(1f))
            }
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth().clickable(onClick = onImport),
                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                shape = RoundedCornerShape(19.dp)
            ) {
                Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AddCircle, null, tint = Purple, modifier = Modifier.size(32.dp))
                    Spacer(Modifier.width(13.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Import your music", color = TextMain, fontWeight = FontWeight.SemiBold)
                        Text("Add audio files stored on your device", color = TextMuted, fontSize = 12.sp)
                    }
                    Icon(Icons.Default.ChevronRight, null, tint = TextMuted)
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = SurfaceDark), shape = RoundedCornerShape(19.dp)) {
                Column(Modifier.padding(18.dp)) {
                    Text("JARVIS COMPATIBLE", color = Purple, fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
                    Text("Music intelligence for MARK VI is part of the VYBE roadmap.", color = TextMain, modifier = Modifier.padding(top = 7.dp))
                    Text("Configure the endpoint in Settings when the JARVIS API is ready.", color = TextMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 5.dp))
                }
            }
        }
    }
}

@Composable
private fun MetricCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier, colors = CardDefaults.cardColors(containerColor = SurfaceDark), shape = RoundedCornerShape(17.dp)) {
        Column(Modifier.padding(15.dp)) {
            Text(label, color = TextMuted, fontSize = 9.sp, letterSpacing = 1.sp)
            Text(value, color = TextMain, fontSize = 27.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SearchTab(
    query: String,
    onQueryChange: (String) -> Unit,
    results: List<MusicTrack>,
    isSearching: Boolean,
    error: String,
    hasKey: Boolean,
    onSearch: () -> Unit,
    onPlay: (MusicTrack) -> Unit
) {
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Text("DISCOVER", color = TextMuted, fontSize = 10.sp, letterSpacing = 2.sp)
        Text("Search YouTube", color = TextMain, fontSize = 27.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 5.dp, bottom = 14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = { Text("Song, artist or album") }
            )
            Spacer(Modifier.width(7.dp))
            IconButton(onClick = onSearch, enabled = !isSearching) {
                Icon(Icons.Default.Search, "Search", tint = Purple)
            }
        }
        if (!hasKey) Text("Add a YouTube API key in Settings to enable search.", color = TextMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        if (isSearching) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 10.dp))
        if (error.isNotBlank()) Text(error, color = Color(0xFFFF9B9B), fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        LazyColumn(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(results) { track ->
                Card(
                    modifier = Modifier.fillMaxWidth().clickable { onPlay(track) },
                    colors = CardDefaults.cardColors(containerColor = SurfaceDark)
                ) {
                    Row(Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.PlayCircle, null, tint = Purple, modifier = Modifier.size(30.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(track.title, color = TextMain, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(track.artist, color = TextMuted, fontSize = 12.sp)
                        }
                        Icon(Icons.Default.PlayArrow, null, tint = TextMain)
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryTab(tracks: List<MusicTrack>, onImport: () -> Unit, onPlay: (MusicTrack) -> Unit) {
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Text("YOUR COLLECTION", color = TextMuted, fontSize = 10.sp, letterSpacing = 2.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("My Library", color = TextMain, fontSize = 27.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = onImport) { Icon(Icons.Default.Add, "Import audio", tint = Purple) }
        }
        if (tracks.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.LibraryMusic, null, tint = Purple, modifier = Modifier.size(52.dp))
                    Text("Your library is waiting", color = TextMain, fontWeight = FontWeight.Bold)
                    Text("Import audio files to get started.", color = TextMuted, fontSize = 12.sp)
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(tracks) { track ->
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { onPlay(track) },
                        colors = CardDefaults.cardColors(containerColor = SurfaceDark)
                    ) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.MusicNote, null, tint = Purple)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(track.title, color = TextMain, maxLines = 1)
                                Text(track.artist, color = TextMuted, fontSize = 12.sp)
                            }
                            Icon(Icons.Default.PlayArrow, null, tint = TextMain)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InsightsTab(playCount: Int, trackCount: Int, endpoint: String, history: List<String>, onSync: () -> Unit) {
    val topArtist = history.map { it.substringAfter("|", "Unknown") }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: "Not enough data"
    val topTrack = history.map { it.substringBefore("|") }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: "Not enough data"
    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("MUSIC INTELLIGENCE", color = TextMuted, fontSize = 10.sp, letterSpacing = 2.sp)
        Text("Your listening", color = TextMain, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        MetricCard("TOTAL PLAY SESSIONS", playCount.toString(), Modifier.fillMaxWidth())
        MetricCard("LOCAL TRACKS", trackCount.toString(), Modifier.fillMaxWidth())
        MetricCard("TOP ARTIST", topArtist, Modifier.fillMaxWidth())
        MetricCard("MOST PLAYED TRACK", topTrack, Modifier.fillMaxWidth())
        Button(onClick = onSync, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Purple)) {
            Icon(Icons.Default.Sync, null)
            Spacer(Modifier.width(8.dp))
            Text("Sync insights to JARVIS")
        }
        Card(colors = CardDefaults.cardColors(containerColor = SurfaceDark), shape = RoundedCornerShape(19.dp)) {
            Column(Modifier.padding(18.dp)) {
                Text("J.A.R.V.I.S. MARK VI", color = Purple, fontWeight = FontWeight.Bold)
                Text(
                    if (endpoint.isBlank()) "Not configured. Add your JARVIS service URL in Settings."
                    else "Endpoint saved. A matching authenticated JARVIS API is required for synchronization.",
                    color = TextMuted,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
        Text(
            "Statistics currently cover playback started inside VYBE. Listening on external apps is not automatically tracked.",
            color = TextMuted,
            fontSize = 12.sp
        )
    }
}

@Composable
private fun MiniPlayer(track: MusicTrack, onClose: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceAlt),
        shape = RoundedCornerShape(15.dp)
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.GraphicEq, null, tint = Purple, modifier = Modifier.size(27.dp))
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(track.title, color = TextMain, maxLines = 1)
                Text(track.artist, color = TextMuted, fontSize = 11.sp)
            }
            IconButton(onClick = onClose) { Icon(Icons.Default.Close, "Stop", tint = TextMuted) }
        }
    }
}

@Composable
private fun YouTubePlayerOverlay(videoId: String, onClose: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Color(0xF5090A12)).padding(16.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("YOUTUBE PLAYER", color = TextMain, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = onClose) { Icon(Icons.Default.Close, "Close player", tint = TextMain) }
        }
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    webViewClient = WebViewClient()
                    val html = """
                        <!doctype html><html><body style="margin:0;background:#090a12">
                        <div id="player"></div>
                        <script src="https://www.youtube.com/iframe_api"></script>
                        <script>
                        let player;
                        function onYouTubeIframeAPIReady() {
                          player = new YT.Player('player', {
                            height:'220', width:'100%', videoId:'$videoId',
                            playerVars:{playsinline:1,rel:0},
                            events:{'onReady': function(event){ event.target.playVideo(); }}
                          });
                        }
                        </script></body></html>
                    """.trimIndent()
                    loadDataWithBaseURL("https://www.youtube.com", html, "text/html", "UTF-8", null)
                }
            },
            modifier = Modifier.fillMaxWidth().height(230.dp)
        )
        Text(
            "Playback uses YouTube's official embedded player. Offline playback and background controls depend on the source's permissions and platform support.",
            color = TextMuted,
            fontSize = 11.sp,
            modifier = Modifier.padding(top = 12.dp)
        )
    }
}


private fun sendJarvisInsights(context: android.content.Context, playCount: Int, history: List<String>) {
    val topArtist = history.map { it.substringAfter("|", "Unknown") }
        .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: "Not enough data"
    val topTrack = history.map { it.substringBefore("|") }
        .groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: "Not enough data"
    val uri = Uri.parse("jarvis://vybe/insights").buildUpon()
        .appendQueryParameter("plays", playCount.toString())
        .appendQueryParameter("topArtist", topArtist)
        .appendQueryParameter("topTrack", topTrack)
        .appendQueryParameter("recent", history.takeLast(5).joinToString(";"))
        .build()
    val intent = Intent(Intent.ACTION_VIEW, uri).setPackage("com.jarvis.markvi")
    runCatching { context.startActivity(intent) }
        .onFailure {
            android.widget.Toast.makeText(context, "Install JARVIS MARK VI to sync insights.", android.widget.Toast.LENGTH_LONG).show()
        }
}

private suspend fun searchYouTube(query: String, key: String): Pair<List<MusicTrack>, String> {
    return try {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://www.googleapis.com/youtube/v3/search?part=snippet&type=video&maxResults=20&q=$encoded&key=$key"
        val request = Request.Builder().url(url).build()
        val client = OkHttpClient()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                emptyList<MusicTrack>() to "YouTube search failed (HTTP " + response.code + "). Check your API key and quota."
            } else {
                val items = JSONObject(body).getJSONArray("items")
                val found = (0 until items.length()).mapNotNull { index ->
                    val item = items.getJSONObject(index)
                    val videoId = item.getJSONObject("id").optString("videoId")
                    val snippet = item.getJSONObject("snippet")
                    if (videoId.isBlank()) null else MusicTrack(
                        title = snippet.optString("title"),
                        artist = snippet.optString("channelTitle"),
                        videoId = videoId
                    )
                }
                found to ""
            }
        }
    } catch (error: Exception) {
        emptyList<MusicTrack>() to (error.message ?: "Could not reach YouTube.")
    }
}
