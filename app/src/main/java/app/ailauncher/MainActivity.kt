package app.ailauncher

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import java.io.IOException
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

private val Context.dataStore by preferencesDataStore(name = "launcher_settings")
private val THEME_MODE_KEY = stringPreferencesKey("theme_mode")
private val GRID_COLUMNS_KEY = intPreferencesKey("grid_columns")
private val WALLPAPER_URI_KEY = stringPreferencesKey("wallpaper_uri")
private val QUICK_NOTE_KEY = stringPreferencesKey("quick_note")
private val FAVORITE_APPS_KEY = androidx.datastore.preferences.core.stringSetPreferencesKey("favorite_apps")
private val APP_FOLDER_ENTRIES_KEY = androidx.datastore.preferences.core.stringSetPreferencesKey("app_folder_entries")
private val ASSISTANT_HISTORY_KEY = stringPreferencesKey("assistant_chat_history")
private val AI_ENDPOINT_KEY = stringPreferencesKey("ai_endpoint")

private val GRID_COLUMN_OPTIONS = listOf(3, 4, 5)
private const val DEFAULT_GRID_COLUMNS = 4
/** On the "Избранные" screen we show this many rows, so the count scales with the column count (4 columns -> 8 apps, as before). */
private const val FAVORITE_ROWS = 2

private data class LauncherSettings(val themeMode: LauncherThemeMode, val gridColumns: Int, val wallpaperUri: String?)

private fun sanitizeGridColumns(value: Int): Int = value.coerceIn(GRID_COLUMN_OPTIONS.first(), GRID_COLUMN_OPTIONS.last())

data class LaunchableApp(val label: String, val packageName: String, val icon: android.graphics.drawable.Drawable)
private enum class LauncherPage { HOME, ASSISTANT, SETTINGS }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val scope = rememberCoroutineScope()
            val settingsFlow = remember {
                applicationContext.dataStore.data
                    .catch { error ->
                        if (error is IOException) emit(emptyPreferences()) else throw error
                    }
                    .map { preferences ->
                        LauncherSettings(
                            themeMode = runCatching {
                                LauncherThemeMode.valueOf(preferences[THEME_MODE_KEY] ?: LauncherThemeMode.SYSTEM.name)
                            }.getOrDefault(LauncherThemeMode.SYSTEM),
                            gridColumns = sanitizeGridColumns(preferences[GRID_COLUMNS_KEY] ?: DEFAULT_GRID_COLUMNS),
                            wallpaperUri = preferences[WALLPAPER_URI_KEY]
                        )
                    }
            }
            // null until DataStore delivers the first value: avoids a visible 4 -> 5 column / theme "jump" on start.
            val loadedSettings by settingsFlow.collectAsState(initial = null)
            val settings = loadedSettings ?: return@setContent

            LauncherTheme(settings.themeMode) {
                LauncherRoot(
                    themeMode = settings.themeMode,
                    gridColumns = settings.gridColumns,
                    wallpaperUri = settings.wallpaperUri,
                    onWallpaperChange = { uri ->
                        scope.launch {
                            applicationContext.dataStore.edit { preferences ->
                                if (uri == null) preferences.remove(WALLPAPER_URI_KEY)
                                else preferences[WALLPAPER_URI_KEY] = uri
                            }
                        }
                    },
                    onThemeChange = { selectedMode ->
                        scope.launch {
                            applicationContext.dataStore.edit { preferences ->
                                preferences[THEME_MODE_KEY] = selectedMode.name
                            }
                        }
                    },
                    onGridColumnsChange = { columns ->
                        scope.launch {
                            applicationContext.dataStore.edit { preferences ->
                                preferences[GRID_COLUMNS_KEY] = sanitizeGridColumns(columns)
                            }
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun LauncherTheme(mode: LauncherThemeMode, content: @Composable () -> Unit) {
    val dark = when (mode) {
        LauncherThemeMode.SYSTEM -> isSystemInDarkTheme()
        LauncherThemeMode.LIGHT -> false
        LauncherThemeMode.DARK -> true
    }
    val context = LocalContext.current
    val scheme = if (android.os.Build.VERSION.SDK_INT >= 31) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else if (dark) darkColorScheme(primary = Color(0xFFD0BCFF))
    else lightColorScheme(primary = Color(0xFF6750A4))
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
private fun LauncherRoot(
    themeMode: LauncherThemeMode,
    gridColumns: Int,
    wallpaperUri: String?,
    onWallpaperChange: (String?) -> Unit,
    onThemeChange: (LauncherThemeMode) -> Unit,
    onGridColumnsChange: (Int) -> Unit
) {
    val context = LocalContext.current
    val pm = context.packageManager
    var launcherClockMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000L)
            launcherClockMillis = System.currentTimeMillis()
        }
    }
    val wallpaperBitmap by produceState<Bitmap?>(initialValue = null, wallpaperUri) {
        value = if (wallpaperUri == null) null else withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.openInputStream(Uri.parse(wallpaperUri))?.use { BitmapFactory.decodeStream(it) } }.getOrNull()
        }
    }
    var page by remember { mutableStateOf(LauncherPage.HOME) }
    var showAllApps by remember { mutableStateOf(false) }
    var showFavoriteEditor by remember { mutableStateOf(false) }
    var showFolderManager by remember { mutableStateOf(false) }
    var openedFolder by remember { mutableStateOf<String?>(null) }
    val folderEntries by remember {
        context.dataStore.data.map { preferences -> preferences[APP_FOLDER_ENTRIES_KEY] ?: emptySet() }
    }.collectAsState(initial = emptySet())
    val appFolders = remember(folderEntries) {
        folderEntries.mapNotNull { entry ->
            val parts = entry.split("\t", limit = 2)
            if (parts.size == 2) parts[0] to parts[1] else null
        }.groupBy({ it.first }, { it.second }).toSortedMap()
    }
    val favoritePackages by remember {
        context.dataStore.data.map { preferences -> preferences[FAVORITE_APPS_KEY] ?: emptySet() }
    }.collectAsState(initial = emptySet())
    val scope = rememberCoroutineScope()
    var search by remember { mutableStateOf("") }
    val apps = remember {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        pm.queryIntentActivities(intent, 0).mapNotNull { info ->
            val label = info.loadLabel(pm)?.toString() ?: return@mapNotNull null
            LaunchableApp(label, info.activityInfo.packageName, info.loadIcon(pm))
        }.distinctBy { it.packageName }.sortedBy { it.label.lowercase(Locale.getDefault()) }
    }
    val visibleApps = apps.filter { it.label.contains(search, ignoreCase = true) }

    Box(Modifier.fillMaxSize()) {
        if (wallpaperBitmap != null) Image(wallpaperBitmap!!.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background.copy(alpha = if (wallpaperBitmap != null) 0.78f else 1f)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text(SimpleDateFormat("EEEE, d MMMM", Locale("ru")).format(Date(launcherClockMillis)).replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(launcherClockMillis)), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Light)
                }
                IconButton(onClick = { page = LauncherPage.SETTINGS }) {
                    Icon(Icons.Default.Settings, contentDescription = "Настройки лаунчера")
                }
            }

            when (page) {
                LauncherPage.HOME -> {
                    AssistantStarCard { page = LauncherPage.ASSISTANT }
                    QuickNoteCard()
                    OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(),
                        placeholder = { Text("Поиск приложений") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true, shape = RoundedCornerShape(26.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(if (showAllApps) "Все приложения" else "Избранные приложения", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        TextButton(onClick = { showAllApps = !showAllApps }) { Text(if (showAllApps) "Главная" else "Все") }
                    }
                    if (!showAllApps && search.isBlank()) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = { showFavoriteEditor = true }) {
                                Text("Настроить избранное")
                            }
                            TextButton(onClick = { showFolderManager = true }) {
                                Text("Папки +")
                            }
                        }
                        if (appFolders.isNotEmpty()) {
                            Row(
                                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                appFolders.forEach { (folderName, packages) ->
                                    AssistChip(
                                        onClick = { openedFolder = folderName },
                                        label = { Text("$folderName (${packages.size})") }
                                    )
                                }
                            }
                        }
                    }
                    val homeApps = if (favoritePackages.isEmpty()) visibleApps.take(gridColumns * FAVORITE_ROWS)
                        else visibleApps.filter { it.packageName in favoritePackages }
                    LazyVerticalGrid(columns = GridCells.Fixed(gridColumns), modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(if (gridColumns >= 5) 4.dp else 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(if (showAllApps || search.isNotBlank()) visibleApps else homeApps, key = { it.packageName }) { app ->
                            AppIcon(app, gridColumns) {
                                pm.getLaunchIntentForPackage(app.packageName)?.let { launch ->
                                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    runCatching { context.startActivity(launch) }
                                }
                            }
                        }
                    }
                }
                LauncherPage.ASSISTANT -> AssistantScreen(
                    apps = apps, onThemeChange = onThemeChange,
                    onOpenSettings = { page = LauncherPage.SETTINGS },
                    onShowApps = { page = LauncherPage.HOME; showAllApps = true },
                    onOpenApp = { app ->
                        pm.getLaunchIntentForPackage(app.packageName)?.let { launch ->
                            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            runCatching { context.startActivity(launch) }
                        }
                    })
                LauncherPage.SETTINGS -> SettingsScreen(themeMode, onThemeChange, gridColumns, onGridColumnsChange, wallpaperUri, onWallpaperChange) { page = LauncherPage.HOME }
            }

            if (showFolderManager) {
                FolderManagerDialog(
                    apps = apps,
                    folders = appFolders,
                    onDismiss = { showFolderManager = false },
                    onSave = { name, selected ->
                        scope.launch { context.dataStore.edit { prefs ->
                            val updated = (prefs[APP_FOLDER_ENTRIES_KEY] ?: emptySet()).filterNot { it.startsWith("$name\t") }.toMutableSet()
                            selected.forEach { pkg -> updated.add("$name\t$pkg") }
                            prefs[APP_FOLDER_ENTRIES_KEY] = updated
                        } }
                        showFolderManager = false
                    },
                    onDelete = { name ->
                        scope.launch { context.dataStore.edit { prefs ->
                            prefs[APP_FOLDER_ENTRIES_KEY] = (prefs[APP_FOLDER_ENTRIES_KEY] ?: emptySet()).filterNot { it.startsWith("$name\t") }.toSet()
                        } }
                    }
                )
            }
            if (openedFolder != null) {
                FolderContentsDialog(
                    name = openedFolder!!,
                    apps = apps.filter { it.packageName in (appFolders[openedFolder] ?: emptyList()) },
                    onDismiss = { openedFolder = null },
                    onOpenApp = { app ->
                        pm.getLaunchIntentForPackage(app.packageName)?.let { launch ->
                            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            runCatching { context.startActivity(launch) }
                        }
                        openedFolder = null
                    }
                )
            }

            if (showFavoriteEditor) {
                FavoriteAppsDialog(
                    apps = apps,
                    selectedPackages = if (favoritePackages.isEmpty()) apps.take(gridColumns * FAVORITE_ROWS).map { it.packageName }.toSet() else favoritePackages,
                    onDismiss = { showFavoriteEditor = false },
                    onSave = { selected ->
                        scope.launch { context.dataStore.edit { it[FAVORITE_APPS_KEY] = selected } }
                        showFavoriteEditor = false
                    }
                )
            }

            if (page != LauncherPage.SETTINGS) {
                NavigationBar {
                    NavigationBarItem(page == LauncherPage.HOME, { page = LauncherPage.HOME }, { Icon(Icons.Default.Apps, null) }, label = { Text("Главная") })
                    NavigationBarItem(page == LauncherPage.ASSISTANT, { page = LauncherPage.ASSISTANT }, { Icon(Icons.Default.AutoAwesome, null) }, label = { Text("ИИ-агент") })
                    NavigationBarItem(false, { page = LauncherPage.SETTINGS }, { Icon(Icons.Default.Settings, null) }, label = { Text("Настройки") })
                }
            }
        }
        }
    }
}

@Composable
private fun FavoriteAppsDialog(
    apps: List<LaunchableApp>,
    selectedPackages: Set<String>,
    onDismiss: () -> Unit,
    onSave: (Set<String>) -> Unit
) {
    var selected by remember { mutableStateOf(selectedPackages) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Избранные приложения") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                apps.forEach { app ->
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            selected = if (app.packageName in selected) selected - app.packageName else selected + app.packageName
                        }.padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = app.packageName in selected, onCheckedChange = { checked ->
                            selected = if (checked) selected + app.packageName else selected - app.packageName
                        })
                        Spacer(Modifier.width(8.dp))
                        Image(app.icon.toBitmap(40, 40).asImageBitmap(), null, Modifier.size(32.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(selected) }) { Text("Сохранить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

@Composable
private fun QuickNoteCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val savedNote by remember {
        context.dataStore.data.map { preferences -> preferences[QUICK_NOTE_KEY] ?: "" }
    }.collectAsState(initial = "")
    var editing by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf("") }

    Card(
        modifier = Modifier.fillMaxWidth().clickable {
            draft = savedNote
            editing = true
        },
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Быстрая заметка", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("Изменить", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            Text(
                savedNote.ifBlank { "Нажми, чтобы записать важную мысль или напоминание." },
                style = MaterialTheme.typography.bodyMedium,
                color = if (savedNote.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    if (editing) {
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("Быстрая заметка") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Напиши заметку…") },
                    minLines = 3,
                    maxLines = 6
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        context.dataStore.edit { preferences ->
                            if (draft.isBlank()) preferences.remove(QUICK_NOTE_KEY)
                            else preferences[QUICK_NOTE_KEY] = draft.trim()
                        }
                    }
                    editing = false
                }) { Text("Сохранить") }
            },
            dismissButton = {
                Row {
                    if (savedNote.isNotBlank()) {
                        TextButton(onClick = {
                            scope.launch { context.dataStore.edit { it.remove(QUICK_NOTE_KEY) } }
                            editing = false
                        }) { Text("Удалить") }
                    }
                    TextButton(onClick = { editing = false }) { Text("Отмена") }
                }
            }
        )
    }
}

@Composable
private fun AssistantStarCard(onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().height(166.dp).clickable(onClick = onClick), shape = RoundedCornerShape(30.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Row(Modifier.fillMaxSize().padding(20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("ТВОЙ ИИ-АГЕНТ", style = MaterialTheme.typography.labelMedium)
                Text("Чем помочь?", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Text("Голосом или текстом", style = MaterialTheme.typography.bodyMedium)
            }
            StarAvatar(88.dp)
        }
    }
}

@Composable
private fun StarAvatar(size: androidx.compose.ui.unit.Dp) {
    Box(Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)), contentAlignment = Alignment.Center) {
        Text("✦", fontSize = (size.value * 0.72f).sp, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun AppIcon(app: LaunchableApp, columns: Int, onClick: () -> Unit) {
    // Icon size and label lines adapt to the column count so 3/4/5 columns all look right.
    val iconSize = when {
        columns <= 3 -> 56.dp
        columns == 4 -> 46.dp
        else -> 40.dp
    }
    val labelLines = if (columns >= 5) 1 else 2
    val iconPx = with(LocalDensity.current) { iconSize.roundToPx() }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(vertical = 7.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        // Rasterised at the real on-screen pixel size, so icons stay sharp at 3 columns and are not oversized at 5.
        val bitmap = remember(app.packageName, iconPx) { app.icon.toBitmap(iconPx, iconPx).asImageBitmap() }
        // contentDescription = null: the label below already names the app (avoids TalkBack reading it twice).
        Image(bitmap, null, Modifier.size(iconSize))
        Spacer(Modifier.height(6.dp))
        Text(
            app.label,
            style = MaterialTheme.typography.labelSmall,
            maxLines = labelLines,
            minLines = labelLines,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private data class AssistantChatMessage(val text: String, val fromUser: Boolean)

private suspend fun requestStarReply(endpoint: String, history: List<AssistantChatMessage>): String =
    withContext(Dispatchers.IO) {
        val base = endpoint.trim().trimEnd('/')
        require(base.startsWith("https://") || base.startsWith("http://")) { "Укажи полный адрес сервера, начиная с https://" }
        val url = java.net.URL("$base/chat")
        val connection = (url.openConnection() as java.net.HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 35000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            val payload = JSONObject().put("messages", JSONArray().apply {
                history.takeLast(12).forEach { message ->
                    put(JSONObject()
                        .put("role", if (message.fromUser) "user" else "assistant")
                        .put("content", message.text.take(4000)))
                }
            })
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = runCatching { JSONObject(response) }.getOrNull()
            if (code !in 200..299) {
                throw IOException(json?.optString("error")?.takeIf { it.isNotBlank() } ?: "Ошибка сервера ($code)")
            }
            json?.optString("reply")?.takeIf { it.isNotBlank() }
                ?: throw IOException("Сервер вернул пустой ответ")
        } finally {
            connection.disconnect()
        }
    }

private suspend fun checkStarServer(endpoint: String): String = withContext(Dispatchers.IO) {
    val base = endpoint.trim().trimEnd('/')
    require(base.startsWith("https://") || base.startsWith("http://")) { "Укажи полный адрес сервера" }
    val connection = (java.net.URL("$base/health").openConnection() as java.net.HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 10000
        readTimeout = 10000
    }
    try {
        if (connection.responseCode !in 200..299) throw IOException("Сервер ответил с ошибкой: ${connection.responseCode}")
        val body = connection.inputStream.bufferedReader().use { it.readText() }
        if (!JSONObject(body).optBoolean("ok")) throw IOException("Сервер не подтвердил готовность")
        "Соединение установлено. Сервер доступен."
    } finally { connection.disconnect() }
}

@Composable
private fun AssistantScreen(
    apps: List<LaunchableApp>,
    onThemeChange: (LauncherThemeMode) -> Unit,
    onOpenSettings: () -> Unit,
    onShowApps: () -> Unit,
    onOpenApp: (LaunchableApp) -> Unit
) {
    var input by remember { mutableStateOf("") }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val endpoint by remember {
        context.dataStore.data.map { it[AI_ENDPOINT_KEY] ?: "" }
    }.collectAsState(initial = "")
    var endpointDraft by remember(endpoint) { mutableStateOf(endpoint) }
    var showServerSettings by remember { mutableStateOf(false) }
    var serverStatus by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val savedHistory by remember {
        context.dataStore.data.map { it[ASSISTANT_HISTORY_KEY] ?: "[]" }
    }.collectAsState(initial = "[]")
    val messages = remember { mutableStateListOf<AssistantChatMessage>() }
    var historyLoaded by remember { mutableStateOf(false) }

    LaunchedEffect(savedHistory) {
        if (!historyLoaded) {
            val restored = runCatching {
                val array = JSONArray(savedHistory)
                (0 until array.length()).map { index ->
                    val item = array.getJSONObject(index)
                    AssistantChatMessage(item.optString("text"), item.optBoolean("user"))
                }
            }.getOrDefault(emptyList())
            messages.clear()
            messages.addAll(restored.takeLast(60))
            if (messages.isEmpty()) messages.add(AssistantChatMessage(
                "Привет! Я Звезда — ассистент AI Launcher. Могу выполнять команды лаунчера и отвечать на вопросы после подключения ИИ-сервера.",
                false
            ))
            historyLoaded = true
        }
    }

    LaunchedEffect(messages.toList(), historyLoaded) {
        if (historyLoaded) {
            val snapshot = JSONArray()
            messages.takeLast(60).forEach { message ->
                snapshot.put(JSONObject().put("text", message.text).put("user", message.fromUser))
            }
            context.dataStore.edit { it[ASSISTANT_HISTORY_KEY] = snapshot.toString() }
        }
    }

    fun sendMessage() {
        val userText = input.trim()
        if (userText.isBlank() || busy) return
        input = ""
        messages.add(AssistantChatMessage(userText, true))
        when (val command = AgentCommandParser.parse(userText)) {
            is AgentCommand.OpenApp -> {
                val match = apps.firstOrNull {
                    it.label.contains(command.query, true) || command.query.contains(it.label, true)
                }
                val answer = if (match != null) {
                    onOpenApp(match)
                    "Открываю ${match.label}."
                } else "Не нашёл приложение «${command.query}». Проверь название или напиши «помощь»."
                messages.add(AssistantChatMessage(answer, false))
            }
            is AgentCommand.SetTheme -> {
                onThemeChange(command.theme)
                val answer = when (command.theme) {
                    LauncherThemeMode.DARK -> "Включил тёмную тему."
                    LauncherThemeMode.LIGHT -> "Включил светлую тему."
                    LauncherThemeMode.SYSTEM -> "Переключил оформление на тему системы."
                }
                messages.add(AssistantChatMessage(answer, false))
            }
            AgentCommand.OpenSettings -> {
                onOpenSettings()
                messages.add(AssistantChatMessage("Открываю настройки лаунчера.", false))
            }
            AgentCommand.ShowApps -> {
                onShowApps()
                messages.add(AssistantChatMessage("Показываю все установленные приложения.", false))
            }
            AgentCommand.Help -> messages.add(AssistantChatMessage(
                "Команды: «Открой YouTube», «Включи тёмную тему», «Открой настройки», «Покажи все приложения». Остальные вопросы отправляются подключённому ИИ-серверу.",
                false
            ))
            is AgentCommand.Unknown -> {
                if (endpoint.isBlank()) {
                    messages.add(AssistantChatMessage("Сначала укажи адрес своего ИИ-сервера: нажми значок настроек рядом с названием чата.", false))
                } else {
                    busy = true
                    scope.launch {
                        try {
                            val reply = requestStarReply(endpoint, messages.toList().dropLast(0))
                            messages.add(AssistantChatMessage(reply, false))
                        } catch (error: Exception) {
                            messages.add(AssistantChatMessage("Не удалось получить ответ: ${error.message ?: "ошибка соединения"}. Проверь адрес сервера и подключение.", false))
                        } finally { busy = false }
                    }
                }
            }
        }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StarAvatar(52.dp)
            Column(Modifier.weight(1f)) {
                Text("Звезда", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(if (endpoint.isBlank()) "Локальные команды · ИИ не настроен" else "ИИ-сервер задан", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = { endpointDraft = endpoint; serverStatus = ""; showServerSettings = true }) {
                Icon(Icons.Default.Settings, contentDescription = "Настройки ИИ-сервера")
            }
            IconButton(onClick = {
                messages.clear()
                messages.add(AssistantChatMessage("Чат очищен. Чем помочь?", false))
            }) { Icon(Icons.Default.DeleteOutline, contentDescription = "Очистить чат") }
        }

        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            messages.forEach { message ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (message.fromUser) Arrangement.End else Arrangement.Start) {
                    Surface(
                        modifier = Modifier.widthIn(max = 320.dp),
                        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = if (message.fromUser) 5.dp else 20.dp, bottomStart = if (message.fromUser) 20.dp else 5.dp),
                        color = if (message.fromUser) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Text(message.text, Modifier.padding(horizontal = 15.dp, vertical = 11.dp), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (busy) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text("Звезда думает…", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = input, onValueChange = { input = it }, modifier = Modifier.weight(1f), placeholder = { Text("Напиши сообщение…") }, shape = RoundedCornerShape(24.dp), maxLines = 4)
            FilledIconButton(onClick = { sendMessage() }, enabled = input.isNotBlank() && !busy, modifier = Modifier.size(52.dp)) {
                Icon(Icons.Default.Send, contentDescription = "Отправить")
            }
        }
        Text(if (endpoint.isBlank()) "Команды работают на устройстве. Для свободного диалога настрой ИИ-сервер." else "Свободные вопросы отправляются на настроенный сервер.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    if (showServerSettings) {
        AlertDialog(
            onDismissRequest = { showServerSettings = false },
            title = { Text("Подключение ИИ") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Вставь URL развёрнутого Worker, например https://имя.аккаунт.workers.dev. Ключ API здесь не нужен.")
                    OutlinedTextField(value = endpointDraft, onValueChange = { endpointDraft = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Адрес сервера") }, singleLine = true)
                    if (serverStatus.isNotBlank()) Text(serverStatus, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    TextButton(enabled = endpointDraft.isNotBlank() && !busy, onClick = {
                        serverStatus = "Проверяю соединение…"
                        scope.launch {
                            serverStatus = try { checkStarServer(endpointDraft) }
                            catch (error: Exception) { "Ошибка: ${error.message ?: "сервер недоступен"}" }
                        }
                    }) { Text("Проверить соединение") }
                    TextButton(onClick = {
                        scope.launch { context.dataStore.edit { it[AI_ENDPOINT_KEY] = endpointDraft.trim().trimEnd('/') } }
                        showServerSettings = false
                    }) { Text("Сохранить") }
                }
            },
            dismissButton = { TextButton(onClick = { showServerSettings = false }) { Text("Отмена") } }
        )
    }
}
@Composable
private fun SettingsScreen(
    themeMode: LauncherThemeMode,
    onThemeChange: (LauncherThemeMode) -> Unit,
    gridColumns: Int,
    onGridColumnsChange: (Int) -> Unit,
    wallpaperUri: String?,
    onWallpaperChange: (String?) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val wallpaperPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            onWallpaperChange(uri.toString())
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("← Назад") }
            Text("Настройки лаунчера", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        }
        Text("Внешний вид", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Text("Тема приложения", style = MaterialTheme.typography.bodyLarge)
        listOf(LauncherThemeMode.SYSTEM to "Как в системе", LauncherThemeMode.LIGHT to "Светлая", LauncherThemeMode.DARK to "Тёмная").forEach { (mode, label) ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { onThemeChange(mode) }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically) {
                RadioButton(themeMode == mode, onClick = { onThemeChange(mode) })
                Spacer(Modifier.width(10.dp)); Text(label)
            }
        }
        HorizontalDivider()
        Text("Персонализация", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Text("Столбцов в сетке приложений", style = MaterialTheme.typography.bodyLarge)
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GRID_COLUMN_OPTIONS.forEach { option ->
                GridColumnsOption(option, option == gridColumns, { onGridColumnsChange(option) }, Modifier.weight(1f))
            }
        }
        Text("Обои главного экрана", style = MaterialTheme.typography.bodyLarge)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { wallpaperPicker.launch(arrayOf("image/*")) }, modifier = Modifier.weight(1f)) { Text(if (wallpaperUri == null) "Выбрать обои" else "Изменить обои") }
            if (wallpaperUri != null) TextButton(onClick = { onWallpaperChange(null) }) { Text("Сбросить") }
        }
        Text("Изображение будет использоваться как фон лаунчера. Выбор сохраняется на устройстве.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        HorizontalDivider()
        Text("AI Launcher · 0.2.0-dev", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun GridColumnsOption(columns: Int, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val container = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow
    val borderColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    val caption = if (columns >= 5) "столбцов" else "столбца"
    Surface(
        modifier = modifier.selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
        shape = RoundedCornerShape(16.dp),
        color = container,
        border = BorderStroke(if (selected) 2.dp else 1.dp, borderColor)
    ) {
        Column(Modifier.padding(vertical = 14.dp, horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // Tiny preview of the column count.
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(columns) {
                    Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = if (selected) 1f else 0.45f)))
                }
            }
            Text("$columns", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(caption, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun FolderManagerDialog(
    apps: List<LaunchableApp>,
    folders: Map<String, List<String>>,
    onDismiss: () -> Unit,
    onSave: (String, Set<String>) -> Unit,
    onDelete: (String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Создать папку") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Название папки") }, singleLine = true)
                Spacer(Modifier.height(8.dp))
                apps.forEach { app ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = app.packageName in selected, onCheckedChange = { checked ->
                            selected = if (checked) selected + app.packageName else selected - app.packageName
                        })
                        Text(app.label)
                    }
                }
                if (folders.isNotEmpty()) {
                    HorizontalDivider()
                    Text("Существующие папки", style = MaterialTheme.typography.titleSmall)
                    folders.keys.forEach { folder ->
                        TextButton(onClick = { onDelete(folder) }) { Text("Удалить: $folder") }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (name.isNotBlank() && selected.isNotEmpty()) onSave(name.trim(), selected) }, enabled = name.isNotBlank() && selected.isNotEmpty()) { Text("Создать") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

@Composable
private fun FolderContentsDialog(
    name: String,
    apps: List<LaunchableApp>,
    onDismiss: () -> Unit,
    onOpenApp: (LaunchableApp) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(name) },
        text = {
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                if (apps.isEmpty()) Text("В папке пока нет доступных приложений.")
                apps.forEach { app ->
                    TextButton(onClick = { onOpenApp(app) }, modifier = Modifier.fillMaxWidth()) {
                        Text(app.label, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } }
    )
}
