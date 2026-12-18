package app.ailauncher

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.IOException
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Context.dataStore by preferencesDataStore(name = "launcher_settings")
private val THEME_MODE_KEY = stringPreferencesKey("theme_mode")

data class LaunchableApp(val label: String, val packageName: String, val icon: android.graphics.drawable.Drawable)
private enum class LauncherPage { HOME, ASSISTANT, SETTINGS }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val scope = rememberCoroutineScope()
            val themeMode by applicationContext.dataStore.data
                .catch { error ->
                    if (error is IOException) emit(emptyPreferences()) else throw error
                }
                .map { preferences ->
                    runCatching {
                        LauncherThemeMode.valueOf(preferences[THEME_MODE_KEY] ?: LauncherThemeMode.SYSTEM.name)
                    }.getOrDefault(LauncherThemeMode.SYSTEM)
                }
                .collectAsState(initial = LauncherThemeMode.SYSTEM)

            LauncherTheme(themeMode) {
                LauncherRoot(themeMode, onThemeChange = { selectedMode ->
                    scope.launch {
                        applicationContext.dataStore.edit { preferences ->
                            preferences[THEME_MODE_KEY] = selectedMode.name
                        }
                    }
                })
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
private fun LauncherRoot(themeMode: LauncherThemeMode, onThemeChange: (LauncherThemeMode) -> Unit) {
    val context = LocalContext.current
    val pm = context.packageManager
    var page by remember { mutableStateOf(LauncherPage.HOME) }
    var showAllApps by remember { mutableStateOf(false) }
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

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text(SimpleDateFormat("EEEE, d MMMM", Locale("ru")).format(Date()).replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Light)
                }
                IconButton(onClick = { page = LauncherPage.SETTINGS }) {
                    Icon(Icons.Default.Settings, contentDescription = "Настройки лаунчера")
                }
            }

            when (page) {
                LauncherPage.HOME -> {
                    AssistantStarCard { page = LauncherPage.ASSISTANT }
                    OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(),
                        placeholder = { Text("Поиск приложений") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true, shape = RoundedCornerShape(26.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(if (showAllApps) "Все приложения" else "Избранные приложения", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        TextButton(onClick = { showAllApps = !showAllApps }) { Text(if (showAllApps) "Главная" else "Все") }
                    }
                    LazyVerticalGrid(columns = GridCells.Fixed(4), modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(if (showAllApps || search.isNotBlank()) visibleApps else visibleApps.take(8), key = { it.packageName }) { app ->
                            AppIcon(app) {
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
                LauncherPage.SETTINGS -> SettingsScreen(themeMode, onThemeChange) { page = LauncherPage.HOME }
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
private fun AppIcon(app: LaunchableApp, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        val bitmap = remember(app.packageName) { app.icon.toBitmap(96, 96).asImageBitmap() }
        Image(bitmap, app.label, Modifier.size(46.dp))
        Spacer(Modifier.height(6.dp))
        Text(app.label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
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
    var response by remember { mutableStateOf("Привет! Я уже умею выполнять несколько локальных команд. Напиши «помощь», чтобы увидеть список.") }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StarAvatar(56.dp)
            Column {
                Text("AI Agent", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text("Локальные команды · без облачного API", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Card(Modifier.fillMaxWidth().weight(1f), shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Звезда", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text(response, style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.weight(1f))
                Text("Примеры: «открой YouTube», «включи тёмную тему», «открой настройки».",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        OutlinedTextField(input, { input = it }, Modifier.fillMaxWidth(), placeholder = { Text("Напиши команду…") },
            trailingIcon = { IconButton(onClick = { response = "Голосовой ввод добавим следующим этапом." }) { Icon(Icons.Default.Mic, "Голосовой ввод") } },
            shape = RoundedCornerShape(24.dp))
        Button(modifier = Modifier.fillMaxWidth(), enabled = input.isNotBlank(), onClick = {
            when (val command = AgentCommandParser.parse(input)) {
                is AgentCommand.OpenApp -> {
                    val match = apps.firstOrNull { it.label.contains(command.query, true) || command.query.contains(it.label, true) }
                    if (match != null) {
                        response = "Открываю ${match.label}."
                        onOpenApp(match)
                    } else response = "Не нашёл приложение «${command.query}»."
                }
                is AgentCommand.SetTheme -> {
                    onThemeChange(command.theme)
                    response = when (command.theme) {
                        LauncherThemeMode.DARK -> "Включил тёмную тему."
                        LauncherThemeMode.LIGHT -> "Включил светлую тему."
                        LauncherThemeMode.SYSTEM -> "Использую тему системы."
                    }
                }
                AgentCommand.OpenSettings -> { response = "Открываю настройки лаунчера."; onOpenSettings() }
                AgentCommand.ShowApps -> { response = "Показываю все приложения."; onShowApps() }
                AgentCommand.Help -> response = "Я могу открыть установленное приложение, переключить тему, показать все приложения или открыть настройки. Управление сообщениями и другими приложениями добавим через следующий слой инструментов."
                is AgentCommand.Unknown -> response = "Пока не умею выполнить эту команду. Попробуй сказать «помощь»."
            }
            input = ""
        }) {
            Icon(Icons.Default.AutoAwesome, null); Spacer(Modifier.width(8.dp)); Text("Выполнить")
        }
    }
}

@Composable
private fun SettingsScreen(themeMode: LauncherThemeMode, onThemeChange: (LauncherThemeMode) -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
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
        Text("Настройки сетки, обоев, виджетов и жестов добавим в следующих версиях.", style = MaterialTheme.typography.bodyMedium)
        HorizontalDivider()
        Text("AI Launcher · 0.2.0-dev", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
