package app.vpsrouter.client.ui

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import app.vpsrouter.client.tunnel.BoxVpnService
import app.vpsrouter.client.App
import app.vpsrouter.client.MainActivity
import app.vpsrouter.client.R
import app.vpsrouter.client.BuildConfig
import app.vpsrouter.client.data.AppLog
import app.vpsrouter.client.diag.CheckResult
import app.vpsrouter.client.diag.CheckState
import app.vpsrouter.client.diag.Diagnostics
import app.vpsrouter.client.panel.PanelState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
private fun SettingRow(title: String, sub: String?, onClick: (() -> Unit)? = null, trailing: @Composable () -> Unit = {}) = Row(
    Modifier.fillMaxWidth().let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(localizedUiText(title))
        sub?.let { Muted(it) }
    }
    trailing()
}

@Composable
fun SettingsScreen(nav: NavController) {
    val app = App.instance
    val ctx = LocalContext.current
    val data by app.repo.data.collectAsState()
    val panelState by app.panel.state.collectAsState()
    val scope = rememberCoroutineScope()
    val s = data.settings
    var dnsDialog by remember { mutableStateOf(false) }
    var languageDialog by remember { mutableStateOf(false) }
    var mtuDialog by remember { mutableStateOf(false) }
    var killInfo by remember { mutableStateOf(false) }
    // Резервная копия: сначала пароль, затем выбор файла.
    var backupMode by remember { mutableStateOf<String?>(null) } // "export" | "import"
    var backupPass by remember { mutableStateOf("") }
    var pendingImport by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val pass = backupPass; backupPass = ""
        scope.launch {
            val r = runCatching {
                val text = withContext(Dispatchers.Default) { app.repo.exportBackup(pass) }
                withContext(Dispatchers.IO) { ctx.contentResolver.openOutputStream(uri)!!.use { it.write(text.toByteArray()) } }
            }
            ctx.toast(r.fold({ "Резервная копия сохранена" }, { "Не удалось сохранить: ${it.message}" }))
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        pendingImport = runCatching { ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()
        if (pendingImport == null) ctx.toast(localizedUiText(ctx, "Не удалось прочитать файл")) else backupMode = "import"
    }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Spacer(Modifier.height(12.dp))
            Text(localizedUiText("Настройки"), fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        item {
            SectionCard {
                SettingRow(ctx.getString(R.string.language), when (s.languageCode) {
                    "en" -> ctx.getString(R.string.language_english)
                    "zh" -> ctx.getString(R.string.language_chinese)
                    else -> ctx.getString(R.string.language_russian)
                }, onClick = { languageDialog = true })
            }
        }
        item {
            SectionCard {
                Text(localizedUiText("Подключение"), fontWeight = FontWeight.SemiBold, color = Pal.accent2)
                SettingRow(localizedUiText("Автоподключение"), localizedUiText("При запуске приложения подключать последний туннель")) {
                    Switch(s.autoConnect, { v -> app.repo.update { it.copy(settings = it.settings.copy(autoConnect = v)) } }, colors = SwitchDefaults.colors(checkedTrackColor = Pal.accent))
                }
                SettingRow(localizedUiText("Автовыбор протокола"), localizedUiText("Если тип соединения заблокирован или «замораживается», перейти на следующий тип того же сервера")) {
                    Switch(s.autoSwitch, { v -> app.repo.update { it.copy(settings = it.settings.copy(autoSwitch = v)) } }, colors = SwitchDefaults.colors(checkedTrackColor = Pal.accent))
                }
                SettingRow(localizedUiText("Резервный вход через CDN"), localizedUiText("Если прямые типы заблокированы (мобильная сеть), автовыбор переходит на вход через CDN. Трафик через CDN платный")) {
                    Switch(s.cdnFront, { v -> app.repo.update { it.copy(settings = it.settings.copy(cdnFront = v)) } }, colors = SwitchDefaults.colors(checkedTrackColor = Pal.accent))
                }
                val toggleSpeed = rememberSpeedToggle()
                SettingRow(localizedUiText("Скорость у камеры"), localizedUiText("Входящая и исходящая скорость VPN в строке состояния")) {
                    Switch(s.speedInStatusBar, { toggleSpeed() }, colors = SwitchDefaults.colors(checkedTrackColor = Pal.accent))
                }
                SettingRow("Kill Switch", localizedUiText("Блокировать интернет, если VPN отключился"), onClick = { killInfo = true })
                SettingRow("DNS", if (s.dnsOverride.isBlank()) localizedUiText("Из конфигурации туннеля") else s.dnsOverride, onClick = { dnsDialog = true })
                SettingRow("MTU", if (s.mtu > 0) s.mtu.toString() else localizedUiText("Автоматически"), onClick = { mtuDialog = true })
                SettingRow(localizedUiText("Маршрутизация"), localizedUiText("Профиль устройства и маршруты панели"), onClick = { nav.navigate("routes") })
            }
        }
        item {
            SectionCard {
                Text(localizedUiText("Инфраструктура"), fontWeight = FontWeight.SemiBold, color = Pal.accent2)
                SettingRow(
                    "Панель VPS Router",
                    when (panelState) {
                        PanelState.ONLINE -> localizedUiTextFormat(ctx, "Онлайн · \${app.panel.activeUrl}", app.panel.activeUrl.orEmpty())
                        PanelState.NOT_CONFIGURED -> localizedUiText("Не подключена")
                        PanelState.NEED_2FA -> localizedUiText("Нужен код 2FA")
                        PanelState.CONNECTING -> localizedUiText("Подключение…")
                        PanelState.OFFLINE -> localizedUiText("Недоступна — автономный режим")
                    },
                    onClick = { nav.navigate("panel") },
                )
                SettingRow(localizedUiText("Проверить соединение"), localizedUiText("DNS, серверы, ретрансляторы, панель"), onClick = { nav.navigate("diagnostics") })
                SettingRow(localizedUiText("Журнал"), localizedUiText("События подключения и операций на серверах"), onClick = { nav.navigate("log") })
                SettingRow(localizedUiText("Права и данные"), localizedUiText("Какие разрешения выданы, что хранится и куда приложение подключается"), onClick = { nav.navigate("permissions") })
            }
        }
        item {
            SectionCard {
                Text(localizedUiText("Резервная копия"), fontWeight = FontWeight.SemiBold, color = Pal.accent2)
                Muted(localizedUiText("Туннели, свои серверы (с SSH-ключами), панель и настройки — в одном файле, зашифрованном вашим паролем."))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                    OutlinedButton(onClick = { backupMode = "export" }) { Text(localizedUiText("Сохранить")) }
                    OutlinedButton(onClick = { importLauncher.launch(arrayOf("*/*")) }) { Text(localizedUiText("Восстановить")) }
                }
            }
        }
        item { UpdateSection() }
        item {
            SectionCard {
                Text(localizedUiText("О приложении"), fontWeight = FontWeight.SemiBold, color = Pal.accent2)
                Row2(localizedUiText("Версия"), BuildConfig.VERSION_NAME)
                // Версии ядер не спрашиваем у нативных библиотек: их загрузка в главном потоке
                // подвешивала экран и роняла приложение (два Go-ядра в одном процессе).
                val backendVersion = app.tunnels.backendVersion()
                Row2(localizedUiText("AmneziaWG"), if (backendVersion == "загрузится при подключении") ctx.getString(R.string.backend_pending) else backendVersion)
                Row2(localizedUiText("Ядра"), BuildConfig.CORE_VERSIONS)
                Row2(localizedUiText("Туннелей / серверов"), "${data.tunnels.size} / ${data.servers.size}")
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (killInfo) AlertDialog(
        onDismissRequest = { killInfo = false },
        title = { Text("Kill Switch") },
        text = { Muted(localizedUiText("Android включает его системно: в настройках VPN откройте шестерёнку у «VPS Router» и включите «Постоянная VPN» и «Блокировать подключения без VPN». Тогда при обрыве туннеля трафик не уйдёт мимо него.")) },
        confirmButton = { TextButton(onClick = { killInfo = false; runCatching { ctx.startActivity(Intent(Settings.ACTION_VPN_SETTINGS)) }.onFailure { ctx.toast(localizedUiText(ctx, "Откройте Настройки → Сеть → VPN")) } }) { Text(localizedUiText("Открыть настройки VPN")) } },
        dismissButton = { TextButton(onClick = { killInfo = false }) { Text(localizedUiText("Закрыть")) } },
    )

    if (languageDialog) AlertDialog(
        onDismissRequest = { languageDialog = false },
        title = { Text(ctx.getString(R.string.language)) },
        text = {
            Column {
                listOf(
                    "ru" to ctx.getString(R.string.language_russian),
                    "en" to ctx.getString(R.string.language_english),
                    "zh" to ctx.getString(R.string.language_chinese),
                ).forEach { (code, label) ->
                    TextButton(onClick = {
                        languageDialog = false
                        scope.launch { app.repo.update { it.copy(settings = it.settings.copy(languageCode = code, languageChosen = true)) } }
                        (ctx as? MainActivity)?.applyLanguage(code)
                        (ctx as? MainActivity)?.recreate()
                    }) { Text(if (s.languageCode == code) "✓ $label" else label) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { languageDialog = false }) { Text(localizedUiText("Закрыть")) } },
    )

    if (dnsDialog) {
        var dns by remember { mutableStateOf(s.dnsOverride) }
        val valid = dns.isBlank() || dns.split(',').map { it.trim() }.all { Regex("""^[\d.]+$|^[0-9a-fA-F:]+$""").matches(it) }
        AlertDialog(
            onDismissRequest = { dnsDialog = false },
            title = { Text(localizedUiText("DNS-серверы")) },
            text = {
                Column {
                    Field(dns, { dns = it }, localizedUiText("Через запятую"), placeholder = "1.1.1.1, 8.8.8.8")
                    Muted(localizedUiText("Пусто — использовать DNS из конфигурации. Для туннелей панели VPS Router лучше оставить пустым: маршруты по доменам работают через DNS панели."))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("1.1.1.1", "8.8.8.8", "9.9.9.9").forEach { d -> TextButton(onClick = { dns = d }) { Text(d, fontSize = 12.sp) } }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = valid, onClick = { dnsDialog = false; scope.launch { applySettings { it.copy(dnsOverride = dns.trim()) } } }) { Text(localizedUiText("Сохранить")) }
            },
            dismissButton = { TextButton(onClick = { dnsDialog = false }) { Text(localizedUiText("Отмена")) } },
        )
    }


    if (mtuDialog) {
        var mtu by remember { mutableStateOf(if (s.mtu > 0) s.mtu.toString() else "") }
        val n = mtu.trim().toIntOrNull()
        val valid = mtu.isBlank() || (n != null && n in 1000..1500)
        AlertDialog(
            onDismissRequest = { mtuDialog = false },
            title = { Text("MTU") },
            text = {
                Column {
                    Field(mtu, { mtu = it.filter(Char::isDigit) }, localizedUiText("От 1000 до 1500"), placeholder = "1400")
                    Muted(localizedUiText("Пусто — автоматически. Уменьшите (1280–1380), если сайты открываются частично или зависают загрузки — так бывает в мобильных сетях."))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("1280", "1380", "1420").forEach { d -> TextButton(onClick = { mtu = d }) { Text(d, fontSize = 12.sp) } }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = valid, onClick = { mtuDialog = false; scope.launch { applySettings { it.copy(mtu = n ?: 0) } } }) { Text(localizedUiText("Сохранить")) }
            },
            dismissButton = { TextButton(onClick = { mtuDialog = false }) { Text(localizedUiText("Отмена")) } },
        )
    }
    backupMode?.let { mode ->
        var pass by remember { mutableStateOf("") }
        var pass2 by remember { mutableStateOf("") }
        var err by remember { mutableStateOf<String?>(null) }
        val export = mode == "export"
        AlertDialog(
            onDismissRequest = { backupMode = null; pendingImport = null },
            title = { Text(if (export) localizedUiText("Пароль для копии") else localizedUiText("Восстановить из копии")) },
            text = {
                Column {
                    if (!export) Muted(localizedUiText("Текущие туннели, серверы и настройки будут заменены данными из копии."))
                    Field(pass, { pass = it }, localizedUiText("Пароль"), password = true)
                    if (export) {
                        Field(pass2, { pass2 = it }, localizedUiText("Повторите пароль"), password = true)
                        Muted(localizedUiText("Без этого пароля копию не восстановить."))
                    }
                    err?.let { Text(it, color = Pal.danger, fontSize = 13.sp) }
                }
            },
            confirmButton = {
                TextButton(enabled = pass.length >= 6 && (!export || pass == pass2), onClick = {
                    if (export) {
                        backupPass = pass; backupMode = null
                        exportLauncher.launch("vps-router-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.ROOT).format(Date()) + ".vpsr")
                    } else {
                        val text = pendingImport ?: return@TextButton
                        scope.launch {
                            val r = runCatching { withContext(Dispatchers.Default) { app.repo.importBackup(text, pass) } }
                            r.onSuccess {
                                backupMode = null; pendingImport = null
                                AppLog.i("Восстановлено из резервной копии")
                                ctx.toast(localizedUiText(ctx, "Данные восстановлены"))
                                if (app.repo.data.value.panel != null) app.panel.connect() else app.panel.forget()
                            }.onFailure { err = it.message }
                        }
                    }
                }) { Text(if (export) localizedUiText("Выбрать файл") else localizedUiText("Восстановить")) }
            },
            dismissButton = { TextButton(onClick = { backupMode = null; pendingImport = null }) { Text(localizedUiText("Отмена")) } },
        )
    }
}

/** «Проверить соединение»: понятные причины проблем и что делать. */
@Composable
fun DiagnosticsScreen(nav: NavController) {
    var results by remember { mutableStateOf<List<CheckResult>?>(null) }
    var running by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun run() = scope.launch { running = true; results = runCatching { Diagnostics.run() }.getOrElse { listOf(CheckResult("Проверка", CheckState.FAIL, it.message ?: "Ошибка")) }; running = false }
    LaunchedEffect(Unit) { run() }

    Column(Modifier.fillMaxSize()) {
        BackBar(localizedUiText("Проверка соединения"), nav) { TextButton(enabled = !running, onClick = { run() }) { Text(localizedUiText("Повторить")) } }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (running) item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp)); Muted(localizedUiText("Проверяем DNS, серверы и панель…"))
                }
            }
            results?.let { list ->
                val fails = list.count { it.state == CheckState.FAIL }
                item {
                    Text(
                        if (fails == 0) "Проблем не найдено" else "Найдено проблем: $fails",
                        fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = if (fails == 0) Pal.ok else Pal.danger,
                    )
                }
                items(list) { r ->
                    SectionCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val (icon, color) = when (r.state) {
                                CheckState.OK -> Icons.Filled.CheckCircle to Pal.ok
                                CheckState.WARN -> Icons.Filled.Warning to Pal.warn
                                CheckState.FAIL -> Icons.Filled.Error to Pal.danger
                            }
                            Icon(icon, null, tint = color, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(10.dp))
                            Text(localizedUiText(r.title), fontWeight = FontWeight.Medium)
                        }
                        Muted(localizedUiText(r.detail), Modifier.padding(top = 4.dp))
                        r.fix?.let { Text(localizedUiTextFormat("Что сделать: \$it", localizedUiText(it)), fontSize = 13.sp, color = Pal.text, modifier = Modifier.padding(top = 4.dp)) }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
fun LogScreen(nav: NavController) {
    val entries by AppLog.entries.collectAsState()
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize()) {
        BackBar(localizedUiText("Журнал"), nav) {
            TextButton(enabled = entries.isNotEmpty(), onClick = { ctx.shareText(entries.joinToString("\n"), "Журнал VPS Router") }) { Text(localizedUiText("Поделиться")) }
            TextButton(enabled = entries.isNotEmpty(), onClick = { AppLog.clear() }) { Text(localizedUiText("Очистить")) }
        }
        if (entries.isEmpty()) Muted(localizedUiText("Журнал пуст. Здесь появятся подключения, вход в панель и операции на серверах."), Modifier.padding(16.dp))
        else LogView(entries.map { e -> if (e.level == 'E') "ERROR " + e.toString() else e.toString() }, Modifier.padding(horizontal = 16.dp))
    }
}
