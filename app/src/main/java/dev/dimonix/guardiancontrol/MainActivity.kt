package dev.dimonix.guardiancontrol

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

private val Bg = Color(0xFF10131A)
private val Panel = Color(0xFF1B202B)
private val Accent = Color(0xFFB7C7FF)
private val Muted = Color(0xFFAAB2C2)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("guardian", Context.MODE_PRIVATE)
        setContent { GuardianScreen(prefs) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GuardianScreen(prefs: android.content.SharedPreferences) {
    var baseUrl by remember { mutableStateOf(prefs.getString("url", "https://chatly-guardian-production.up.railway.app") ?: "https://chatly-guardian-production.up.railway.app") }
    var token by remember { mutableStateOf(prefs.getString("token", "") ?: "") }
    var online by remember { mutableStateOf<String?>(null) }
    var monitoring by remember { mutableStateOf<Boolean?>(null) }
    var alerts by remember { mutableStateOf(listOf<JSONObject>()) }
    var clearedAlertIds by remember { mutableStateOf(prefs.getStringSet("cleared_alert_ids", emptySet())?.toSet() ?: emptySet()) }
    fun alertKey(alert: JSONObject): String = alert.optString("id").takeIf { it.isNotBlank() } ?: alert.toString()
    fun visibleAlerts(array: JSONArray): List<JSONObject> =
        (0 until array.length()).mapNotNull { array.optJSONObject(it) }
            .filterNot { alertKey(it) in clearedAlertIds }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("Укажи адрес Guardian и ключ доступа") }
    var showCommands by remember { mutableStateOf(false) }
    var pauseMenu by remember { mutableStateOf(false) }
    var confirmStop by remember { mutableStateOf(false) }
    var lastError by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    suspend fun request(path: String, method: String = "GET", body: JSONObject? = null): JSONObject =
        withContext(Dispatchers.IO) {
            val root = baseUrl.trim().trimEnd('/')
            require(root.startsWith("https://")) { "Нужен HTTPS-адрес Railway" }
            require(token.isNotBlank()) { "Введи ключ доступа" }
            val connection = (URL(root + path).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 10000
                readTimeout = 10000
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Content-Type", "application/json")
                if (body != null) {
                    doOutput = true
                    outputStream.use { it.write(body.toString().toByteArray()) }
                }
            }
            try {
                val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
                val text = stream.bufferedReader().use { it.readText() }
                if (connection.responseCode !in 200..299) error("HTTP ${connection.responseCode}: $text")
                JSONObject(text)
            } finally { connection.disconnect() }
        }

    LaunchedEffect(baseUrl, token) {
        if (token.isNotBlank()) {
            while (true) {
                try {
                    val result = request("/api/control/alerts")
                    val array = result.optJSONArray("alerts") ?: JSONArray()
                    alerts = visibleAlerts(array)
                } catch (_: Exception) { }
                delay(15000)
            }
        }
    }

    fun runAction(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        prefs.edit().putString("url", baseUrl.trim()).putString("token", token).apply()
        scope.launch {
            try { block() } catch (e: Exception) { message = e.message ?: "Не удалось выполнить запрос" }
            finally { busy = false }
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent, background = Bg, surface = Panel,
            onPrimary = Color(0xFF18213A), onBackground = Color.White,
            onSurface = Color.White
        )
    ) {
        Scaffold(containerColor = Bg, topBar = {
            TopAppBar(
                title = { Column {
                    Text("Chatly Guardian", fontSize = 21.sp)
                    Text("CONTROL CENTER", color = Muted, fontSize = 10.sp, letterSpacing = 2.sp)
                } },
                navigationIcon = { Icon(Icons.Rounded.Shield, null, tint = Accent, modifier = Modifier.padding(start = 16.dp).size(28.dp)) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Bg)
            )
        }) { padding ->
            Column(
                Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(24.dp)) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Hub, null, tint = Accent)
                            Spacer(Modifier.width(8.dp))
                            Text("Состояние Guardian", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.weight(1f))
                            Surface(color = if (online == "online") Color(0xFF174B39) else Color(0xFF343947), shape = RoundedCornerShape(30.dp)) {
                                Text(online?.uppercase() ?: "НЕ ПРОВЕРЕНО", modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), fontSize = 10.sp)
                            }
                        }
                        Text(if (monitoring == true) "Наблюдение за игроками включено" else if (monitoring == false) "Наблюдение выключено" else "Подключись, чтобы получить статус", color = Muted)
                        Button(onClick = { runAction {
                            val result = request("/api/control/status")
                            online = result.optString("state", "unknown")
                            monitoring = result.optBoolean("monitoring")
                            lastError = result.optString("lastError", "")
                            message = "Статус обновлён"
                        } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.Refresh, null); Spacer(Modifier.width(8.dp)); Text("Обновить статус")
                        }
                    }
                }

                Text("УПРАВЛЕНИЕ ПРОВЕРКОЙ", color = Muted, fontSize = 11.sp, letterSpacing = 1.5.sp)
                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(24.dp)) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Наблюдение Guardian", style = MaterialTheme.typography.titleMedium)
                                Text("Сигналы о необычных перемещениях", color = Muted, fontSize = 12.sp)
                            }
                            Switch(
                                checked = monitoring == true,
                                onCheckedChange = { enabled ->
                                    runAction {
                                        val result = request("/api/control/monitoring", "POST", JSONObject().put("enabled", enabled))
                                        monitoring = result.optBoolean("monitoring")
                                        message = if (enabled) "Наблюдение включено" else "Наблюдение выключено"
                                    }
                                },
                                enabled = !busy && monitoring != null
                            )
                        }
                        Text("Это вспомогательные сигналы для ручной проверки, а не доказательство нарушений.", color = Muted, fontSize = 12.sp)
                    }
                }

                Text("ОПОВЕЩЕНИЯ", color = Muted, fontSize = 11.sp, letterSpacing = 1.5.sp)
                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(24.dp)) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("События Guardian", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            Text("${alerts.count { it.optString("decision") == "pending" }} новых", color = Accent, fontSize = 12.sp)
                        }
                        OutlinedButton(onClick = { runAction {
                            val result = request("/api/control/alerts")
                            val array = result.optJSONArray("alerts") ?: JSONArray()
                            alerts = visibleAlerts(array)
                            message = "Оповещения обновлены"
                        } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.Notifications, null); Spacer(Modifier.width(8.dp)); Text("Обновить оповещения")
                        }
                        OutlinedButton(
                            onClick = {
                                val updated = clearedAlertIds + alerts.map { alertKey(it) }
                                clearedAlertIds = updated
                                prefs.edit().putStringSet("cleared_alert_ids", updated).apply()
                                alerts = emptyList()
                                message = "Оповещения очищены на этом устройстве"
                            },
                            enabled = !busy && alerts.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.DeleteSweep, null); Spacer(Modifier.width(8.dp)); Text("Очистить")
                        }
                        if (alerts.isEmpty()) {
                            Text("Пока нет событий. Новые оповещения появятся здесь.", color = Muted, fontSize = 12.sp)
                        } else {
                            alerts.forEach { alert ->
                                HorizontalDivider(color = Color.White.copy(alpha = .08f))
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(alert.optString("title"), style = MaterialTheme.typography.titleSmall)
                                    Text(alert.optString("details"), color = Muted, fontSize = 12.sp)
                                    val decision = alert.optString("decision", "pending")
                                    if (decision == "pending") {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(onClick = {
                                                runAction {
                                                    request("/api/control/alerts/decision", "POST", JSONObject().put("id", alert.optString("id")).put("decision", "accept"))
                                                    val refreshed = request("/api/control/alerts")
                                                    val array = refreshed.optJSONArray("alerts") ?: JSONArray()
                                                    alerts = visibleAlerts(array)
                                                    message = "Оповещение принято к сведению"
                                                }
                                            }, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Принять") }
                                            OutlinedButton(onClick = {
                                                runAction {
                                                    request("/api/control/alerts/decision", "POST", JSONObject().put("id", alert.optString("id")).put("decision", "reject"))
                                                    val refreshed = request("/api/control/alerts")
                                                    val array = refreshed.optJSONArray("alerts") ?: JSONArray()
                                                    alerts = visibleAlerts(array)
                                                    message = "Оповещение отклонено"
                                                }
                                            }, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Отклонить") }
                                        }
                                    } else {
                                        Text(if (decision == "accept") "Принято" else "Отклонено", color = Muted, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }
                Text("БЫСТРЫЕ ДЕЙСТВИЯ", color = Muted, fontSize = 11.sp, letterSpacing = 1.5.sp)
                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(24.dp)) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { runAction {
                            request("/api/control/reconnect", "POST", JSONObject())
                            online = "connecting"
                            message = "Запрос отправлен. Проверяю соединение с Minecraft…"
                            delay(3000)
                            val status = request("/api/control/status")
                            online = status.optString("state", "unknown")
                            monitoring = status.optBoolean("monitoring")
                            lastError = status.optString("lastError", "")
                            message = if (online == "online") "Guardian подключён к Minecraft" else "Guardian пока не подключился. Смотри причину ниже."
                        } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(8.dp)); Text("Включить бота")
                        }
                        Button(onClick = { pauseMenu = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.Timer, null); Spacer(Modifier.width(8.dp)); Text("Выключить через…")
                        }
                        OutlinedButton(onClick = { showCommands = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.Terminal, null); Spacer(Modifier.width(8.dp)); Text("Список команд")
                        }
                        OutlinedButton(onClick = { confirmStop = true }, enabled = !busy, modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFFB4AB))) {
                            Icon(Icons.Rounded.PowerSettingsNew, null); Spacer(Modifier.width(8.dp)); Text("Выключить сейчас")
                        }
                    }
                }

                if (confirmStop) {
                    AlertDialog(
                        onDismissRequest = { confirmStop = false },
                        title = { Text("Выключить Guardian?") },
                        text = { Text("Бот отключится от Minecraft. Для запуска потребуется нажать «Включить бота».", color = Muted) },
                        confirmButton = {
                            TextButton(onClick = {
                                confirmStop = false
                                runAction {
                                    request("/api/control/shutdown-now", "POST", JSONObject())
                                    online = "paused"
                                    message = "Guardian отключён вручную."
                                }
                            }) { Text("Выключить") }
                        },
                        dismissButton = { TextButton(onClick = { confirmStop = false }) { Text("Отмена") } },
                        containerColor = Panel
                    )
                }

                if (pauseMenu) {
                    AlertDialog(
                        onDismissRequest = { pauseMenu = false },
                        title = { Text("Пауза Guardian") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Выбери, на сколько минут отключить бота. После паузы он подключится автоматически.", color = Muted, fontSize = 12.sp)
                                listOf(5, 10, 15, 30, 60, 120).forEach { minutes ->
                                    OutlinedButton(
                                        onClick = {
                                            pauseMenu = false
                                            runAction {
                                                val result = request("/api/control/shutdown", "POST", JSONObject().put("minutes", minutes))
                                                online = result.optString("state", "paused")
                                                message = "Guardian на паузе $minutes мин. Автоподключение после окончания паузы."
                                            }
                                        },
                                        enabled = !busy,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(if (minutes == 120) "Пауза на 2 часа" else "Пауза на $minutes минут")
                                    }
                                }
                            }
                        },
                        confirmButton = { TextButton(onClick = { pauseMenu = false }) { Text("Отмена") } },
                        containerColor = Panel
                    )
                }

                if (showCommands) {
                    AlertDialog(
                        onDismissRequest = { showCommands = false },
                        title = { Text("Команды Guardian") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Нажми на команду — приложение отправит её серверу.", color = Muted, fontSize = 12.sp)
                                Button(onClick = {
                                    showCommands = false
                                    runAction {
                                        val result = request("/api/control/monitoring", "POST", JSONObject().put("enabled", true))
                                        monitoring = result.optBoolean("monitoring")
                                        message = "Наблюдение включено"
                                    }
                                }, modifier = Modifier.fillMaxWidth()) { Text("Включить наблюдение") }
                                OutlinedButton(onClick = {
                                    showCommands = false
                                    runAction {
                                        val result = request("/api/control/monitoring", "POST", JSONObject().put("enabled", false))
                                        monitoring = result.optBoolean("monitoring")
                                        message = "Наблюдение выключено"
                                    }
                                }, modifier = Modifier.fillMaxWidth()) { Text("Выключить наблюдение") }
                                OutlinedButton(onClick = {
                                    showCommands = false
                                    runAction {
                                        request("/api/control/reconnect", "POST", JSONObject())
                                        message = "Команда переподключения отправлена"
                                    }
                                }, modifier = Modifier.fillMaxWidth()) { Text("Переподключить Guardian") }
                                OutlinedButton(onClick = {
                                    showCommands = false
                                    runAction {
                                        val result = request("/api/control/status")
                                        online = result.optString("state", "unknown")
                                        monitoring = result.optBoolean("monitoring")
                                        message = "Статус обновлён"
                                    }
                                }, modifier = Modifier.fillMaxWidth()) { Text("Показать статус") }
                                OutlinedButton(onClick = { showCommands = false; pauseMenu = true },
                                    modifier = Modifier.fillMaxWidth()) { Text("Выключить на время…") }
                            }
                        },
                        confirmButton = { TextButton(onClick = { showCommands = false }) { Text("Закрыть") } },
                        containerColor = Panel
                    )
                }

                Text("ПОДКЛЮЧЕНИЕ", color = Muted, fontSize = 11.sp, letterSpacing = 1.5.sp)
                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(24.dp)) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(value = baseUrl, onValueChange = { baseUrl = it }, modifier = Modifier.fillMaxWidth(), label = { Text("HTTPS-адрес сервиса Railway") }, singleLine = true)
                        OutlinedTextField(value = token, onValueChange = { token = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Ключ доступа") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                        Text("Ключ хранится только на этом устройстве. Не отправляй его в чат и не добавляй в GitHub.", color = Muted, fontSize = 11.sp)
                        OutlinedButton(onClick = { runAction {
                            val result = request("/api/control/status")
                            online = result.optString("state", "unknown")
                            monitoring = result.optBoolean("monitoring")
                            lastError = result.optString("lastError", "")
                            message = if (online == "online") "Связь с Guardian работает" else "Guardian доступен, состояние Minecraft: $online"
                        } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.Link, null); Spacer(Modifier.width(8.dp)); Text("Проверить подключение")
                        }
                    }
                }

                if (busy) LinearProgressIndicator(progress = 0.5f, modifier = Modifier.fillMaxWidth())
                Text(message, color = Muted, fontSize = 12.sp)
                if (lastError.isNotBlank()) {
                    Text("Причина: $lastError", color = Color(0xFFFFB4AB), fontSize = 12.sp)
                }
                Text("Chatly Guardian Control • 1.0.1", color = Muted.copy(alpha = .65f), fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
            }
        }
    }
}
