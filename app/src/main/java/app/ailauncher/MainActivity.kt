package app.ailauncher

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class LaunchableApp(val label: String, val packageName: String, val icon: android.graphics.drawable.Drawable)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { LauncherTheme { LauncherRoot() } }
    }
}

@Composable
private fun LauncherTheme(content: @Composable () -> Unit) {
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    val context = LocalContext.current
    val scheme = if (android.os.Build.VERSION.SDK_INT >= 31) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else if (dark) darkColorScheme(primary = Color(0xFFD0BCFF)) else lightColorScheme(primary = Color(0xFF6750A4))
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
private fun LauncherRoot() {
    val context = LocalContext.current
    var showApps by remember { mutableStateOf(false) }
    var showAssistant by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    val pm = context.packageManager
    val apps = remember {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        pm.queryIntentActivities(intent, 0)
            .mapNotNull { info ->
                val name = info.loadLabel(pm)?.toString() ?: return@mapNotNull null
                LaunchableApp(name, info.activityInfo.packageName, info.loadIcon(pm))
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase(Locale.getDefault()) }
    }
    val filtered = apps.filter { it.label.contains(search, ignoreCase = true) }

    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 22.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text(SimpleDateFormat("EEEE, d MMMM", Locale("ru")).format(Date()).replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.titleMedium)
                    Text(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Light)
                }
                IconButton(onClick = { runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS)) } }) {
                    Icon(Icons.Default.Settings, contentDescription = "Настройки")
                }
            }

            if (showAssistant) {
                AssistantPanel(onBack = { showAssistant = false })
            } else {
                Card(
                    modifier = Modifier.fillMaxWidth().height(170.dp).clickable { showAssistant = true },
                    shape = RoundedCornerShape(30.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Box(Modifier.fillMaxSize().padding(20.dp)) {
                        Column(Modifier.align(Alignment.CenterStart), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(34.dp))
                            Text("Чем помочь?", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                            Text("Открой ИИ-ассистента", style = MaterialTheme.typography.bodyMedium)
                        }
                        Text("✦", Modifier.align(Alignment.CenterEnd), fontSize = 76.sp, color = MaterialTheme.colorScheme.primary)
                    }
                }

                OutlinedTextField(
                    value = search, onValueChange = { search = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Поиск приложений") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp)
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(if (showApps) "Все приложения" else "Приложения", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = { showApps = !showApps }) { Text(if (showApps) "Главная" else "Все") }
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(if (showApps || search.isNotBlank()) filtered else filtered.take(8), key = { it.packageName }) { app ->
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable {
                                val launch = pm.getLaunchIntentForPackage(app.packageName)
                                if (launch != null) runCatching { context.startActivity(launch) }
                            }.padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            val iconBitmap = remember(app.packageName) { app.icon.toBitmap(96, 96).asImageBitmap() }
                            androidx.compose.foundation.Image(
                                bitmap = iconBitmap,
                                contentDescription = app.label,
                                modifier = Modifier.size(46.dp)
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(app.label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                }
                NavigationBar {
                    NavigationBarItem(selected = true, onClick = { showAssistant = false }, icon = { Icon(Icons.Default.Apps, null) }, label = { Text("Домой") })
                    NavigationBarItem(selected = false, onClick = { showAssistant = true }, icon = { Icon(Icons.Default.AutoAwesome, null) }, label = { Text("Ассистент") })
                }
            }
        }
    }
}

@Composable
private fun AssistantPanel(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        TextButton(onClick = onBack) { Text("← На главный экран") }
        Box(
            Modifier.fillMaxWidth().weight(1f),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(116.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                    Text("✦", fontSize = 76.sp, color = MaterialTheme.colorScheme.primary)
                }
                Text("AI Assistant", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                Text("Звезда твоего телефона", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Локальный интерфейс готов. Подключение ИИ-модели — следующий этап.", style = MaterialTheme.typography.bodyMedium)
            }
        }
        var message by remember { mutableStateOf("") }
        OutlinedTextField(
            value = message, onValueChange = { message = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Напиши сообщение…") },
            singleLine = true,
            shape = RoundedCornerShape(24.dp)
        )
        Button(onClick = { message = "" }, modifier = Modifier.fillMaxWidth(), enabled = message.isNotBlank()) {
            Text("Отправить")
        }
    }
}
