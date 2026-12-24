package app.vpsrouter.client.ui

import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.navigation.NavController
import app.vpsrouter.client.App
import app.vpsrouter.client.data.AppSettings
import app.vpsrouter.client.data.PanelRoute
import app.vpsrouter.client.data.RouteMode
import app.vpsrouter.client.data.viaApps
import app.vpsrouter.client.panel.PanelState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Изменить настройки и, если туннель включён, переподключить его с новыми правилами. */
suspend fun applySettings(fn: (AppSettings) -> AppSettings) {
    val app = App.instance
    app.repo.update { it.copy(settings = fn(it.settings)) }
    val active = app.tunnels.status.value.activeId?.let { app.repo.tunnel(it) } ?: return
    app.tunnels.restartIfActive(active)
}

@Composable
fun RoutesScreen(nav: NavController) {
    val app = App.instance
    val data by app.repo.data.collectAsState()
    val panelState by app.panel.state.collectAsState()
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    val s = data.settings
    var busy by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var addDomainTo by remember { mutableStateOf<PanelRoute?>(null) }
    var expanded by remember { mutableStateOf(setOf<Int>()) }
    var editExcept by remember { mutableStateOf(false) }
    val online = panelState == PanelState.ONLINE

    fun act(label: String, block: suspend () -> Unit) = scope.launch {
        busy = label
        try { block() } catch (e: Exception) { ctx.toast(e.message ?: "Ошибка") }
        busy = null
    }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Spacer(Modifier.height(12.dp))
            Text(localizedUiText("Маршруты"), fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Muted(localizedUiText("Какие приложения этого телефона идут через VPN. Действует для любого сервера; включённый VPN переподключится сам."))
        }
        item {
            SectionCard {
                Text(localizedUiText("Через VPN идут"), fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                listOf(
                    Triple(RouteMode.ALL, "Все приложения", "Самый простой и надёжный вариант"),
                    Triple(RouteMode.EXCLUDE_APPS, "Все, кроме выбранных", "Например, банк или игра идут напрямую"),
                    Triple(RouteMode.ONLY_APPS, "Только выбранные", "Например, только браузер и YouTube"),
                ).forEach { (mode, label, hint) ->
                    Row(Modifier.fillMaxWidth().clickable { scope.launch { applySettings { it.copy(routeMode = mode) } } }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(s.routeMode == mode, { scope.launch { applySettings { it.copy(routeMode = mode) } } })
                        Column { Text(localizedUiText(label)); Muted(localizedUiText(hint)) }
                    }
                }
                val list = when (s.routeMode) { RouteMode.EXCLUDE_APPS -> s.apps; RouteMode.ONLY_APPS -> s.viaApps; else -> null }
                if (list != null) {
                    OutlinedButton(onClick = { nav.navigate("apps") }, modifier = Modifier.padding(start = 12.dp, top = 4.dp)) {
                        Text(when {
                            list.isEmpty() -> "Выбрать приложения"
                            s.routeMode == RouteMode.ONLY_APPS -> "Через VPN: ${list.size} прил."
                            else -> "Напрямую: ${list.size} прил."
                        })
                    }
                    if (list.isEmpty()) Muted(localizedUiText("Пока ничего не выбрано — через VPN идут все приложения."), Modifier.padding(start = 12.dp, top = 4.dp))
                }
            }
        }

        item {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(localizedUiText("Домашняя сеть напрямую"), fontWeight = FontWeight.SemiBold)
                        Muted(localizedUiText("Роутер, принтер, NAS (192.168.x.x, 10.x.x.x) доступны при включённом VPN"))
                    }
                    Switch(s.bypassLan, { v -> scope.launch { applySettings { it.copy(bypassLan = v) } } }, colors = SwitchDefaults.colors(checkedTrackColor = Pal.accent))
                }
            }
        }

        item {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(localizedUiText("Российские сайты мимо VPN"), fontWeight = FontWeight.SemiBold)
                        Muted(localizedUiText("Сайты .ru/.su/.рф, российские адреса и сервисы проверки IP открываются напрямую с телефона: адрес VPN-сервера им не виден, а приложения видят ваш обычный IP. Работает с соединениями sing-box."))
                    }
                    Switch(s.ruDirect, { v -> scope.launch { applySettings { it.copy(ruDirect = v) } } }, colors = SwitchDefaults.colors(checkedTrackColor = Pal.accent))
                }
                if (s.ruDirect) TextButton(onClick = { editExcept = true }) {
                    Text(if (s.ruDirectExcept.isEmpty()) localizedUiText("Исключения: всё равно через VPN") else localizedUiTextFormat("Через VPN всё равно: \${s.ruDirectExcept.size}", s.ruDirectExcept.size))
                }
            }
        }

        item {
            SectionCard {
                Text(localizedUiText("Только РФ для приложений"), fontWeight = FontWeight.SemiBold)
                Muted(localizedUiText("Российские приложения (Ozon, банки, МЭШ…) никогда не ходят через VPN-сервер; зарубежные адреса — наблюдать или блокировать. Журнал: куда ходит каждое приложение."))
                Spacer(Modifier.height(6.dp))
                OutlinedButton(onClick = { nav.navigate("rfonly") }) {
                    Text(if (s.rfOnlyApps.isEmpty()) localizedUiText("Настроить") else localizedUiTextFormat("Приложений: \${s.rfOnlyApps.size} · ", s.rfOnlyApps.size) + if (s.rfOnlyBlock) localizedUiText("запрет") else localizedUiText("наблюдение"))
                }
            }
        }

        item {
            SectionCard {
                Text(localizedUiText("Скрыть VPN от приложений"), fontWeight = FontWeight.SemiBold)
                Muted(localizedUiText("МЭШ, банки, Госуслуги проверяют, включён ли VPN. Отмеченные приложения всегда идут напрямую и VPN не замечают — при любом режиме выше."))
                Spacer(Modifier.height(6.dp))
                OutlinedButton(onClick = { nav.navigate("apps/hidden") }) {
                    Text(if (s.hiddenApps.isEmpty()) localizedUiText("Выбрать приложения") else localizedUiTextFormat("Скрыто от: \${s.hiddenApps.size} прил.", s.hiddenApps.size))
                }
            }
        }

        // Маршруты по сайтам задаются в панели VPS Router: без панели этого раздела нет.
        if (data.panel != null) item {
            val cur = app.tunnels.status.value.activeId ?: data.lastTunnelId
            if (data.tunnels.firstOrNull { it.id == cur }?.source.let { it != null && it != "panel" }) {
                Muted(localizedUiText("Выбранный сейчас сервер — не VPS Router: маршруты ниже действуют только при подключении через VPS Router."), Modifier.padding(bottom = 6.dp))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(localizedUiText("Маршруты VPS Router"), fontWeight = FontWeight.SemiBold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                when (panelState) {
                    PanelState.ONLINE -> StatusPill(localizedUiText("панель онлайн"), Pal.ok)
                    PanelState.NOT_CONFIGURED -> {}
                    else -> StatusPill(localizedUiText("только просмотр"), Pal.warn)
                }
            }
            when {
                !online -> Muted(localizedUiTextFormat("Панель недоступна — показаны сохранённые маршруты (\${ago(data.panelCache.fetchedAt)}). Изменения станут доступны, когда панель ответит.", ago(data.panelCache.fetchedAt)))
            }
            busy?.let { Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)); Muted(it) } }
        }
        if (data.panel != null) {
            if (data.panelCache.routes.isEmpty()) item { Muted(if (online) localizedUiText("В панели нет групп маршрутов.") else localizedUiText("Маршруты ещё не загружались.")) }
            else {
                item {
                    Field(query, { query = it }, localizedUiText("Поиск: группа или домен"))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled = online && busy == null, onClick = { act("Обновление…") { app.panel.refresh() } }) { Text(localizedUiText("Обновить")) }
                        OutlinedButton(enabled = online && busy == null, onClick = { act("Применение на сервере…") { ctx.toast(app.panel.client!!.apply()) } }) { Text(localizedUiText("Применить")) }
                    }
                }
                val q = query.trim().lowercase()
                val list = data.panelCache.routes.filter { r -> q.isEmpty() || r.name.lowercase().contains(q) || r.rules.any { it.lowercase().contains(q) } }
                if (list.isEmpty()) item { Muted(localizedUiText("Ничего не найдено")) }
                items(list, key = { it.id }) { r ->
                    val open = r.id in expanded || (q.isNotEmpty() && r.rules.any { it.lowercase().contains(q) })
                    SectionCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).clickable { expanded = if (r.id in expanded) expanded - r.id else expanded + r.id }) {
                                Text(r.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Muted(listOfNotNull(r.target?.let { "→ $it" } ?: "напрямую", "правил: ${r.rules.size}").joinToString(" · "))
                            }
                            Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = Pal.muted)
                            Switch(r.enabled, { v ->
                                act(if (v) "Включение «${r.name}»…" else "Выключение «${r.name}»…") { app.panel.client!!.setRouteEnabled(r.id, v); app.panel.refresh() }
                            }, enabled = online && busy == null, colors = SwitchDefaults.colors(checkedTrackColor = Pal.accent))
                        }
                        if (open) {
                            r.rules.take(60).forEach { Text(it.substringAfter(':'), fontSize = 13.sp, color = Pal.text.copy(alpha = .85f)) }
                            if (r.rules.size > 60) Muted(localizedUiTextFormat("… ещё \${r.rules.size - 60}", r.rules.size - 60))
                            TextButton(enabled = online, onClick = { addDomainTo = r }) { Text(localizedUiText("+ Добавить домен")) }
                        }
                    }
                }
            }
            item {
                Muted(localizedUiText("Маршрутизация по доменам работает через DNS: если приложение ходит по IP напрямую или использует свой DoH, правило может не сработать."))
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (editExcept) {
        var text by remember { mutableStateOf(s.ruDirectExcept.joinToString("\n")) }
        AlertDialog(
            onDismissRequest = { editExcept = false },
            title = { Text(localizedUiText("Через VPN всё равно")) },
            text = {
                Column {
                    Field(text, { text = it }, localizedUiText("Домены, по одному в строке"), singleLine = false, minLines = 4, placeholder = "example.ru")
                    Muted(localizedUiText("Российские сайты, которые заблокированы у провайдера или должны видеть адрес сервера. Поддомены включаются."))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val list = text.split('\n', ',', ' ').map { it.trim().lowercase().removePrefix("https://").removePrefix("http://").substringBefore('/') }
                        .filter { Regex("""^([a-z0-9-]+\.)+[a-z0-9-]{2,}$""").matches(it) }.distinct()
                    editExcept = false
                    scope.launch { applySettings { it.copy(ruDirectExcept = list) } }
                }) { Text(localizedUiText("Сохранить")) }
            },
            dismissButton = { TextButton(onClick = { editExcept = false }) { Text(localizedUiText("Отмена")) } },
        )
    }

    addDomainTo?.let { r ->
        var domain by remember { mutableStateOf("") }
        val valid = Regex("""^([a-z0-9-]+\.)+[a-z]{2,}$""").matches(domain.trim().lowercase())
        AlertDialog(
            onDismissRequest = { addDomainTo = null },
            title = { Text(localizedUiTextFormat("Домен в «\${r.name}»", r.name)) },
            text = { Column { Field(domain, { domain = it }, localizedUiText("Домен"), placeholder = "example.com"); Muted(localizedUiText("Поддомены тоже попадут в группу. После добавления нажмите «Применить».")) } },
            confirmButton = {
                TextButton(enabled = valid, onClick = {
                    addDomainTo = null
                    act("Добавление ${domain.trim()}…") { app.panel.client!!.addDomain(r.id, domain); app.panel.refresh(); ctx.toast(localizedUiText(ctx, "Добавлено. Нажмите «Применить», чтобы сервер начал использовать правило.")) }
                }) { Text(localizedUiText("Добавить")) }
            },
            dismissButton = { TextButton(onClick = { addDomainTo = null }) { Text(localizedUiText("Отмена")) } },
        )
    }
}

private data class AppInfo(val pkg: String, val label: String, val icon: Drawable?)

/** Выбор приложений для профилей «Всё, кроме…» / «Только…». */
@Composable
fun AppPickerScreen(nav: NavController, hidden: Boolean = false, rfOnly: Boolean = false) {
    val app = App.instance
    val ctx = LocalContext.current
    val data by app.repo.data.collectAsState()
    val scope = rememberCoroutineScope()
    var apps by remember { mutableStateOf<List<AppInfo>?>(null) }
    var query by remember { mutableStateOf("") }
    val only = !hidden && !rfOnly && data.settings.routeMode == RouteMode.ONLY_APPS
    var selected by remember { mutableStateOf((if (rfOnly) data.settings.rfOnlyApps else if (hidden) data.settings.hiddenApps else if (only) data.settings.viaApps else data.settings.apps).toSet()) }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            val pm = ctx.packageManager
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), PackageManager.MATCH_ALL)
                .map { it.activityInfo.applicationInfo }
                .distinctBy { it.packageName }
                .filter { it.packageName != ctx.packageName }
                .map { AppInfo(it.packageName, it.loadLabel(pm).toString(), runCatching { it.loadIcon(pm) }.getOrNull()) }
                .sortedBy { it.label.lowercase() }
        }
    }

    Column(Modifier.fillMaxSize()) {
        BackBar(if (rfOnly) "Только РФ" else if (hidden) "Скрыть VPN от" else if (only) "Только через VPN" else "Напрямую, мимо VPN", nav) {
            TextButton(onClick = {
                scope.launch {
                    applySettings {
                        when {
                            rfOnly -> it.copy(rfOnlyApps = selected.sorted())
                            hidden -> it.copy(hiddenApps = selected.sorted())
                            only -> it.copy(onlyApps = selected.sorted())
                            // Старый общий список становится списком «только выбранные», чтобы он не потерялся.
                            else -> it.copy(apps = selected.sorted(), onlyApps = it.onlyApps ?: it.apps)
                        }
                    }
                }
                nav.popBackStack()
            }) { Text(localizedUiTextFormat("Готово (\${selected.size})", selected.size)) }
        }
        Field(query, { query = it }, localizedUiText("Поиск приложения"), modifier = Modifier.padding(horizontal = 16.dp))
        val list = apps
        if (list == null) Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        else {
            val q = query.trim().lowercase()
            val suggested = if (hidden || rfOnly) list.filter { RuApps.isLikely(it.pkg, it.label) }.map { it.pkg }.toSet() else emptySet()
            val shown = list.filter { q.isEmpty() || it.label.lowercase().contains(q) || it.pkg.contains(q) }
                .sortedWith(compareByDescending<AppInfo> { it.pkg in selected }.thenByDescending { it.pkg in suggested })
            if ((hidden || rfOnly) && suggested.any { it !in selected }) TextButton(onClick = { selected = selected + suggested }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text(localizedUiTextFormat("Отметить российские приложения (\${suggested.count { it !in selected }})", suggested.count { it !in selected }))
            }
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
                if (shown.isEmpty()) item { Muted(localizedUiText("Ничего не найдено"), Modifier.padding(16.dp)) }
                items(shown, key = { it.pkg }) { a ->
                    val on = a.pkg in selected
                    Row(
                        Modifier.fillMaxWidth().clickable { selected = if (on) selected - a.pkg else selected + a.pkg }.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val bmp = remember(a.pkg) { a.icon?.let { runCatching { it.toBitmap(96, 96).asImageBitmap() }.getOrNull() } }
                        if (bmp != null) Image(bmp, null, Modifier.size(36.dp)) else Spacer(Modifier.size(36.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (a.pkg in suggested) "${a.pkg} · " + (if (rfOnly) localizedUiText("российское приложение") else localizedUiText("обычно проверяет VPN")) else a.pkg, fontSize = 11.sp, color = if (a.pkg in suggested) Pal.warn else Pal.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Checkbox(on, { selected = if (on) selected - a.pkg else selected + a.pkg })
                    }
                }
            }
        }
    }
}
