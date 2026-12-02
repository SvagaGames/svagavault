package com.svaga.vault

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.delay
import org.json.JSONObject

// ======================= shared bits =======================

private val PLATFORM_COLORS = mapOf(
    "nes" to Color(0xFFE0364A), "snes" to Color(0xFF8B6CFF), "gb" to Color(0xFF7FA34A), "gbc" to Color(0xFF3DB3A0), "gba" to Color(0xFF5B3FD6),
    "nds" to Color(0xFF6E7A8A), "md" to Color(0xFF2F6BFF), "sms" to Color(0xFF2B9AE0), "gg" to Color(0xFF1C9C8C), "n64" to Color(0xFF1FA37A),
)
fun platformColor(p: String) = PLATFORM_COLORS[p] ?: Purple

@Composable
fun PlatformTag(p: String, name: String) {
    Text(name, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(platformColor(p)).padding(horizontal = 6.dp, vertical = 2.dp))
}

@Composable
fun KindTag(it: Item) {
    when {
        it.isOpen -> Pill(tr("Открытая", "Open"), Green)
        it.status == "pending" -> Pill(tr("На проверке", "In review"), Amber)
        else -> Pill(tr("Личная копия", "Personal copy"), Muted)
    }
}

@Composable
fun ItemRow(it: Item, vm: Vm) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { vm.open(Route.ItemR(it.id)) }.padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)).background(platformColor(it.platform).copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
            Text(it.ext?.uppercase()?.take(3) ?: "?", color = platformColor(it.platform), fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(it.title, color = Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Caption(listOfNotNull(it.platformName, it.region, it.version, sizeText(it.size)).joinToString(" · "), maxLines = 1)
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                KindTag(it)
                if (!it.isOpen) { Spacer(Modifier.width(6.dp)); Caption(it.owner.name, maxLines = 1) }
                if (it.downloads > 0) { Spacer(Modifier.width(6.dp)); Caption("⬇ ${it.downloads}") }
            }
        }
        vm.downloading[it.id]?.let { p -> Text("${(p * 100).toInt()}%", color = Cyan, fontSize = 12.sp) }
    }
}

@Composable
fun ItemCard(it: Item, vm: Vm) {
    Column(Modifier.width(150.dp).clip(RoundedCornerShape(16.dp)).background(Panel).clickable { vm.open(Route.ItemR(it.id)) }.padding(12.dp)) {
        PlatformTag(it.platform, it.platformName)
        Spacer(Modifier.height(8.dp))
        Text(it.title, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.height(38.dp))
        Caption(listOfNotNull(it.region, it.version).joinToString(" · ").ifBlank { sizeText(it.size) }, maxLines = 1)
        Caption("⬇ ${it.downloads}", maxLines = 1)
    }
}

@Composable
fun ItemCardRow(title: String, items: List<Item>, vm: Vm) {
    if (items.isEmpty()) return
    SectionHeader(title, Modifier.padding(horizontal = 16.dp))
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(items, key = { it.id }) { ItemCard(it, vm) }
    }
    Spacer(Modifier.height(18.dp))
}

// ======================= home =======================

@Composable
fun HomeScreen(vm: Vm) {
    val me = vm.me
    val h = vm.home
    LaunchedEffect(Unit) { vm.loadHome() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Logo(Modifier.weight(1f), size = 15.sp)
            if (me?.canModerate == true) IconBtn(Icons.Filled.AdminPanelSettings, { vm.open(Route.Admin) }, badge = h?.pending ?: 0, tint = Amber)
            Spacer(Modifier.width(8.dp))
            IconBtn(Icons.Filled.Settings, { vm.open(Route.Settings) })
        }
        if (h == null) { LoadingBox(Modifier.fillMaxWidth().height(240.dp)); return@Column }
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("${h.open}", tr("в открытой", "open"), Modifier.weight(1f), accent = Green) { vm.select(Tab.LIBRARY) }
            StatTile("${h.members}", tr("участников", "members"), Modifier.weight(1f), accent = Cyan) { vm.select(Tab.COMMUNITY) }
            StatTile("${h.mine}", tr("моих файлов", "my files"), Modifier.weight(1f), accent = Purple) { vm.select(Tab.MINE) }
        }
        if (me != null && !me.canDownload) {
            SvCard(Modifier.fillMaxWidth().padding(16.dp), border = Amber, padding = 12.dp) {
                Body(tr("Скачивание из открытой библиотеки откроет Создатель или модератор. Свои файлы ты можешь скачивать всегда.",
                    "The Creator or a moderator unlocks downloads from the open library. You can always download your own files."), size = 14.sp, color = Muted)
            }
        } else Spacer(Modifier.height(16.dp))
        if (h.open == 0) {
            EmptyState(tr("Открытая библиотека пока пуста", "The open library is empty so far"),
                hint = tr("Добавь homebrew или игры с открытой лицензией — после проверки их увидят все участники.", "Add homebrew or openly licensed games: once checked, every member sees them."),
                action = tr("Добавить", "Add"), onAction = { vm.select(Tab.ADD) })
        }
        ItemCardRow(tr("Новинки", "New"), h.fresh, vm)
        ItemCardRow(tr("Популярное", "Popular"), h.popular, vm)
        ItemCardRow(tr("Для тебя", "For you"), h.recommended, vm)
        if (h.platforms.isNotEmpty()) {
            SectionHeader(tr("Платформы", "Platforms"), Modifier.padding(horizontal = 16.dp))
            h.platforms.forEach { p ->
                Row(Modifier.fillMaxWidth().clickable { vm.open(Route.PlatformR(p.key, p.name)) }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    PlatformTag(p.key, p.name)
                    Spacer(Modifier.weight(1f))
                    Caption("${p.count}")
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

// ======================= catalogue =======================

@Composable
fun LibraryScreen(vm: Vm, platformKey: String = "", platformName: String? = null) {
    var q by remember { mutableStateOf(vm.pendingQuery ?: "") }
    var platform by remember { mutableStateOf(platformKey) }
    var region by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf("title") }
    var openOnly by remember { mutableStateOf(false) }
    var items by remember { mutableStateOf<List<Item>?>(null) }
    var platforms by remember { mutableStateOf<List<PlatformCount>>(emptyList()) }
    LaunchedEffect(Unit) { vm.pendingQuery = null; runCatching { platforms = vm.bg { vm.api.platforms() }.filter { it.count > 0 } } }
    LaunchedEffect(q, platform, region, sort, openOnly) {
        delay(350)
        try { items = vm.bg { vm.api.library(q.trim(), platform, region, sort, 0, openOnly) } } catch (e: Exception) { vm.toast = vm.errorText(e) }
    }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            if (platformName != null) TopBar(platformName, { vm.back() })
            else Row(Modifier.fillMaxWidth().padding(16.dp)) { H1(tr("Каталог", "Catalogue")) }
            SearchBar(q, { q = it }, tr("Название, жанр, разработчик", "Title, genre, developer"), Modifier.padding(horizontal = 16.dp))
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SvChip(tr("Только открытая", "Open only"), openOnly, { openOnly = !openOnly }, accent = Green)
                listOf("title" to tr("А–Я", "A–Z"), "new" to tr("Новые", "New"), "popular" to tr("Популярные", "Popular")).forEach { (k, n) ->
                    SvChip(n, sort == k, { sort = k })
                }
                listOf("USA", "Europe", "Japan", "Russia").forEach { r -> SvChip(r, region == r, { region = if (region == r) "" else r }, accent = Amber) }
            }
            if (platformName == null && platforms.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SvChip(tr("Все платформы", "All platforms"), platform == "", { platform = "" })
                    platforms.forEach { p -> SvChip(p.name, platform == p.key, { platform = p.key }, accent = platformColor(p.key), count = p.count) }
                }
            }
            Spacer(Modifier.height(6.dp))
            Caption(tr("Личные копии участников видны в каталоге, но скачивает их только владелец.", "Members' personal copies show in the catalogue, but only their owner can download them."), Modifier.padding(horizontal = 16.dp))
            Spacer(Modifier.height(6.dp))
        }
        val list = items
        if (list == null) item { LoadingBox(Modifier.fillMaxWidth().height(160.dp)) }
        else if (list.isEmpty()) item { EmptyState(tr("Ничего не нашлось", "Nothing found")) }
        else items(list, key = { it.id }) { ItemRow(it, vm) }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

// ======================= item =======================

@Composable
fun ItemScreen(vm: Vm, id: String) {
    val ctx = LocalContext.current
    var page by remember(id) { mutableStateOf<ItemPage?>(null) }
    var err by remember(id) { mutableStateOf<String?>(null) }
    var tick by remember(id) { mutableIntStateOf(0) }
    var proposing by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var rejecting by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(id, tick) { try { page = vm.bg { vm.api.item(id) }; err = null } catch (e: Exception) { err = vm.errorText(e) } }
    val saveAs = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val p = page ?: return@rememberLauncherForActivityResult
        if (uri != null) vm.io {
            vm.bg { ctx.contentResolver.openOutputStream(uri)!!.use { out -> vm.localFile(p.item).inputStream().use { it.copyTo(out) } } }
            vm.toast = tr("Сохранено", "Saved")
        }
    }
    val p = page
    if (p == null) {
        Column { TopBar("", { vm.back() }); if (err != null) ErrorState(err!!, { tick++ }) else LoadingBox(Modifier.fillMaxSize()) }
        return
    }
    val it = p.item
    val local = vm.isDownloaded(it)
    fun playInEmulator() {
        val f = vm.localFile(it)
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        try {
            ctx.startActivity(Intent("com.svaga.emulator.IMPORT").setPackage("com.svaga.emulator").setDataAndType(uri, "application/octet-stream")
                .putExtra("title", it.title).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (e: ActivityNotFoundException) {
            vm.toast = tr("Svaga Emulator не установлен или устарел — обнови его", "Svaga Emulator isn't installed or is outdated")
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TopBar("", { vm.back() }, actions = {
            IconBtn(if (p.favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, {
                vm.io { vm.bg { vm.api.favorite(it.id, !p.favorite) }; tick++ }
            }, tint = if (p.favorite) Pink else Ink)
        })
        Column(Modifier.padding(horizontal = 16.dp)) {
            PlatformTag(it.platform, it.platformName)
            Spacer(Modifier.height(8.dp))
            Text(it.title, color = Ink, fontSize = 24.sp, fontWeight = FontWeight.Bold, lineHeight = 29.sp)
            Caption(listOfNotNull(it.region, it.version, it.year?.toString(), it.developer, it.genre).joinToString(" · "))
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                KindTag(it)
                Spacer(Modifier.width(8.dp))
                Caption(tr("добавил ", "added by ") + it.owner.name, Modifier.clickable { })
            }
            if (it.isOpen && it.license != null) { Spacer(Modifier.height(6.dp)); Caption("⚖️ " + licenseName(it.license) + (it.licenseNote?.let { n -> " — $n" } ?: "")) }
            it.rejectReason?.takeIf { _ -> it.mine && !it.isOpen }?.let { r -> Spacer(Modifier.height(8.dp)); Body(tr("Не принят в открытую библиотеку: ", "Not accepted to the open library: ") + r, color = Red, size = 14.sp) }
            Spacer(Modifier.height(14.dp))
            // download
            val prog = vm.downloading[it.id]
            when {
                prog != null -> { ProgressLine(prog, Cyan); Caption(tr("Скачиваю… ${(prog * 100).toInt()}%", "Downloading… ${(prog * 100).toInt()}%")) }
                local -> {
                    SvButton(tr("Играть в Svaga Emulator", "Play in Svaga Emulator"), { playInEmulator() }, Modifier.fillMaxWidth(), icon = Icons.Filled.SportsEsports)
                    Spacer(Modifier.height(8.dp))
                    SvButton(tr("Сохранить в папку", "Save to a folder"), { saveAs.launch(it.filename ?: "${it.title}.${it.ext}") }, Modifier.fillMaxWidth(), kind = BtnKind.Secondary, icon = Icons.Filled.SaveAlt)
                }
                p.canDownload -> SvButton(tr("Скачать · ${sizeText(it.size)}", "Download · ${sizeText(it.size)}"), { vm.download(it) { tick++ } }, Modifier.fillMaxWidth(), icon = Icons.Filled.Download)
                p.blocked == "permission" -> SvCard(Modifier.fillMaxWidth(), padding = 12.dp, border = Amber) {
                    Body(tr("Скачивание из открытой библиотеки откроет Создатель или модератор.", "The Creator or a moderator unlocks downloads from the open library."), size = 14.sp, color = Muted)
                }
                else -> SvCard(Modifier.fillMaxWidth(), padding = 12.dp) {
                    Body(tr("Это личная копия участника ${it.owner.name}: скачивает её только владелец.", "This is ${it.owner.name}'s personal copy: only the owner can download it."), size = 14.sp, color = Muted)
                }
            }
            // owner actions
            if (it.mine && !it.isOpen) {
                Spacer(Modifier.height(10.dp))
                if (it.status == "pending") {
                    SvCard(Modifier.fillMaxWidth(), padding = 12.dp, border = Amber) {
                        Body(tr("На проверке у модераторов: ${licenseName(it.license)}", "Under review: ${licenseName(it.license)}"), size = 14.sp)
                        Spacer(Modifier.height(6.dp))
                        SvButton(tr("Отозвать", "Withdraw"), { vm.io { vm.bg { vm.api.withdraw(it.id) }; tick++ } }, kind = BtnKind.Ghost)
                    }
                } else SvButton(tr("Предложить в открытую библиотеку", "Propose for the open library"), { proposing = true }, Modifier.fillMaxWidth(), kind = BtnKind.Secondary, icon = Icons.Filled.Public)
            }
            if (it.mine || p.canModerate) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SvButton(tr("Изменить", "Edit"), { editing = true }, Modifier.weight(1f), kind = BtnKind.Secondary, icon = Icons.Filled.Edit)
                    SvButton(tr("Удалить", "Delete"), { confirmDelete = true }, Modifier.weight(1f), kind = BtnKind.Danger, icon = Icons.Filled.Delete)
                }
            }
            if (p.canModerate && it.status == "pending") {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SvButton(tr("Принять", "Accept"), { vm.io { vm.bg { vm.api.approve(it.id) }; vm.toast = tr("В открытой библиотеке", "In the open library"); tick++ } }, Modifier.weight(1f))
                    SvButton(tr("Отклонить", "Decline"), { rejecting = "reject" }, Modifier.weight(1f), kind = BtnKind.Danger)
                }
            }
            if (p.canModerate && it.isOpen) {
                Spacer(Modifier.height(8.dp))
                SvButton(tr("Убрать из открытой библиотеки", "Take out of the open library"), { rejecting = "unpublish" }, Modifier.fillMaxWidth(), kind = BtnKind.Ghost)
            }
            it.description?.let { d -> Spacer(Modifier.height(16.dp)); Body(d, size = 14.sp) }
            Spacer(Modifier.height(16.dp))
            SectionHeader(tr("Файл", "File"))
            listOfNotNull(
                tr("Имя", "Name") to (it.filename ?: "—"),
                tr("Размер", "Size") to "${sizeText(it.size)} (${it.size})",
                "CRC32" to (it.crc32 ?: "—"), "MD5" to (it.md5 ?: "—"), "SHA-256" to it.sha256,
                tr("Скачиваний", "Downloads") to "${it.downloads}",
            ).forEach { (k, v) ->
                Row(Modifier.padding(vertical = 3.dp)) {
                    Caption(k, Modifier.width(100.dp))
                    Text(v, color = Ink, fontSize = 12.sp, fontFamily = if (k.length <= 7 && k.uppercase() == k) FontFamily.Monospace else FontFamily.Default)
                }
            }
            if (p.versions.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                SectionHeader(tr("Другие версии и регионы", "Other versions and regions"), count = p.versions.size)
            }
        }
        p.versions.forEach { v ->
            Row(Modifier.fillMaxWidth().clickable { vm.open(Route.ItemR(v.id)) }.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Body(v.title, Modifier.weight(1f), size = 14.sp, maxLines = 1)
                Caption(listOfNotNull(v.region, v.version).joinToString(" · "))
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (proposing) ProposeDialog(vm, it) { ok -> proposing = false; if (ok) tick++ }
    if (editing) EditDialog(vm, it) { editing = false; tick++ }
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false }, containerColor = Panel,
        title = { Text(tr("Удалить «${it.title}»?", "Delete \"${it.title}\"?"), color = Ink) },
        text = { Body(tr("Запись исчезнет из Vault. Если файл больше никому не нужен, он удалится и с Диска.", "The entry leaves Vault. If nobody else has the file, it's removed from the Disk too."), color = Muted) },
        confirmButton = { TextButton({ confirmDelete = false; vm.io { vm.bg { vm.api.delete(it.id) }; vm.localFile(it).delete(); vm.loadMine(); vm.back() } }) { Text(tr("Удалить", "Delete"), color = Red) } },
        dismissButton = { TextButton({ confirmDelete = false }) { Text(tr("Отмена", "Cancel"), color = Muted) } })
    rejecting?.let { mode ->
        var reason by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { rejecting = null }, containerColor = Panel,
            title = { Text(if (mode == "reject") tr("Отклонить", "Decline") else tr("Убрать из открытой", "Take out"), color = Ink) },
            text = { SvField(reason, { r -> reason = r.take(500) }, tr("Причина (увидит владелец)", "Reason (the owner sees it)"), Modifier.fillMaxWidth(), singleLine = false, minLines = 2) },
            confirmButton = {
                TextButton({
                    rejecting = null
                    vm.io { vm.bg { if (mode == "reject") vm.api.reject(it.id, reason.trim()) else vm.api.unpublish(it.id, reason.trim()) }; tick++ }
                }) { Text(tr("Готово", "Done"), color = Red) }
            },
            dismissButton = { TextButton({ rejecting = null }) { Text(tr("Отмена", "Cancel"), color = Muted) } })
    }
}

@Composable
private fun ProposeDialog(vm: Vm, it: Item, done: (Boolean) -> Unit) {
    var license by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    val needNote = license == "permission" || license == "open_license"
    AlertDialog(onDismissRequest = { done(false) }, containerColor = Panel,
        title = { Text(tr("В открытую библиотеку", "To the open library"), color = Ink) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Body(tr("Открытая библиотека — только для того, что можно раздавать. На каком основании?", "The open library is only for what may be shared. On what basis?"), size = 14.sp, color = Muted)
                Spacer(Modifier.height(8.dp))
                listOf("homebrew", "public_domain", "open_license", "permission").forEach { l ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { license = l }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (license == l) "🔘" else "⚪", fontSize = 16.sp)
                        Spacer(Modifier.width(8.dp))
                        Body(licenseName(l), size = 14.sp)
                    }
                }
                if (needNote) {
                    Spacer(Modifier.height(6.dp))
                    SvField(note, { n -> note = n.take(1000) }, if (license == "permission") tr("Кто и как дал разрешение (ссылка, письмо)", "Who gave permission and how (link, letter)") else tr("Какая лицензия, ссылка", "Which licence, a link"),
                        Modifier.fillMaxWidth(), singleLine = false, minLines = 2)
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { confirm = !confirm }) {
                    Checkbox(confirm, { c -> confirm = c }, colors = CheckboxDefaults.colors(checkedColor = Cyan))
                    Caption(tr("Подтверждаю: этот файл можно свободно раздавать участникам.", "I confirm this file may be freely shared with members."), maxLines = 3)
                }
                Caption(tr("Коммерческие игры без разрешения правообладателя остаются в личной коллекции.", "Commercial games without the rights holder's permission stay in your personal collection."), maxLines = 3)
            }
        },
        confirmButton = {
            TextButton({
                val l = license ?: return@TextButton
                vm.io { vm.bg { vm.api.propose(it.id, l, note.trim()) }; vm.toast = tr("Отправлено на проверку", "Sent for review"); done(true) }
            }, enabled = license != null && confirm && (!needNote || note.trim().length >= 5)) { Text(tr("Отправить", "Send"), color = Cyan) }
        },
        dismissButton = { TextButton({ done(false) }) { Text(tr("Отмена", "Cancel"), color = Muted) } })
}

@Composable
private fun EditDialog(vm: Vm, it: Item, done: () -> Unit) {
    var title by remember { mutableStateOf(it.title) }
    var region by remember { mutableStateOf(it.region ?: "") }
    var version by remember { mutableStateOf(it.version ?: "") }
    var year by remember { mutableStateOf(it.year?.toString() ?: "") }
    var developer by remember { mutableStateOf(it.developer ?: "") }
    var genre by remember { mutableStateOf(it.genre ?: "") }
    var about by remember { mutableStateOf(it.description ?: "") }
    AlertDialog(onDismissRequest = done, containerColor = Panel,
        title = { Text(tr("Описание", "Details"), color = Ink) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SvField(title, { v -> title = v.take(200) }, tr("Название", "Title"), Modifier.fillMaxWidth()); Spacer(Modifier.height(6.dp))
                Row { SvField(region, { v -> region = v.take(60) }, tr("Регион", "Region"), Modifier.weight(1f)); Spacer(Modifier.width(6.dp)); SvField(version, { v -> version = v.take(60) }, tr("Версия", "Version"), Modifier.weight(1f)) }
                Spacer(Modifier.height(6.dp))
                Row { SvField(year, { v -> year = v.filter(Char::isDigit).take(4) }, tr("Год", "Year"), Modifier.weight(1f), keyboard = KeyboardType.Number); Spacer(Modifier.width(6.dp)); SvField(genre, { v -> genre = v.take(60) }, tr("Жанр", "Genre"), Modifier.weight(1f)) }
                Spacer(Modifier.height(6.dp))
                SvField(developer, { v -> developer = v.take(100) }, tr("Разработчик", "Developer"), Modifier.fillMaxWidth()); Spacer(Modifier.height(6.dp))
                SvField(about, { v -> about = v.take(4000) }, tr("Описание", "Description"), Modifier.fillMaxWidth(), singleLine = false, minLines = 3)
            }
        },
        confirmButton = {
            TextButton({
                val f = JSONObject().put("title", title.trim()).put("region", region.trim().ifBlank { JSONObject.NULL }).put("version", version.trim().ifBlank { JSONObject.NULL })
                    .put("developer", developer.trim().ifBlank { JSONObject.NULL }).put("genre", genre.trim().ifBlank { JSONObject.NULL })
                    .put("description", about.trim().ifBlank { JSONObject.NULL }).put("year", year.toIntOrNull() ?: JSONObject.NULL)
                vm.io { vm.bg { vm.api.edit(it.id, f) }; done() }
            }, enabled = title.isNotBlank()) { Text(tr("Сохранить", "Save"), color = Cyan) }
        },
        dismissButton = { TextButton(done) { Text(tr("Отмена", "Cancel"), color = Muted) } })
}

// ======================= add =======================

@Composable
fun AddScreen(vm: Vm) {
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.startAdd(uri) }
    val st = vm.add
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        H1(tr("Добавить игру", "Add a game"))
        Spacer(Modifier.height(10.dp))
        Body(tr("Выбери файл игры (.nes, .sfc, .gb, .gbc, .gba, .md, .n64, .nds и др., без архивов). Vault определит платформу, посчитает CRC32, MD5 и SHA-256 и проверит дубли. Файл попадёт в твою личную коллекцию на Яндекс Диске Svaga.",
            "Pick a game file (.nes, .sfc, .gb, .gbc, .gba, .md, .n64, .nds and more, no archives). Vault detects the platform, computes CRC32, MD5 and SHA-256 and checks for duplicates. The file goes to your personal collection on the Svaga Yandex Disk."), color = Muted, size = 14.sp)
        Spacer(Modifier.height(16.dp))
        val busy = st != null && st.stage in setOf("hash", "check", "upload")
        SvButton(tr("Выбрать файл", "Pick a file"), { pick.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth(), icon = Icons.Filled.UploadFile, enabled = !busy)
        Spacer(Modifier.height(16.dp))
        if (st != null) SvCard(Modifier.fillMaxWidth()) {
            Body(st.name, weight = FontWeight.SemiBold)
            if (st.size > 0) Caption(sizeText(st.size))
            Spacer(Modifier.height(8.dp))
            when (st.stage) {
                "hash" -> { Caption(tr("Считаю контрольные суммы…", "Computing checksums…")); ProgressLine(st.progress, Purple) }
                "check" -> Caption(tr("Проверяю дубли…", "Checking for duplicates…"))
                "upload" -> { Caption(tr("Загружаю на Диск… ${(st.progress * 100).toInt()}%", "Uploading to the Disk… ${(st.progress * 100).toInt()}%")); ProgressLine(st.progress, Cyan) }
                "exists" -> {
                    val e = st.existing!!
                    Body(if (e.mine) tr("Этот файл уже есть в твоей коллекции.", "This file is already in your collection.") else tr("Этот файл уже есть в открытой библиотеке — загружать не нужно.", "This file is already in the open library: no need to upload."), color = Green, size = 14.sp)
                    Spacer(Modifier.height(8.dp))
                    SvButton(tr("Открыть", "Open"), { vm.open(Route.ItemR(e.id)) }, kind = BtnKind.Secondary)
                }
                "done" -> {
                    val r = st.result!!
                    Body(when (r.duplicate) {
                        "mine" -> tr("Уже было в твоей коллекции.", "Already in your collection.")
                        "open" -> tr("Добавлено в личную коллекцию. Этот файл уже есть и в открытой библиотеке.", "Added to your collection. The file is also in the open library.")
                        "stored" -> tr("Добавлено. Такой файл уже хранился — второй раз место не занял.", "Added. The same file was already stored, so it took no extra space.")
                        else -> tr("Готово! Файл в твоей личной коллекции.", "Done! The file is in your personal collection.")
                    }, color = Green, size = 14.sp)
                    Caption("${r.item.platformName} · ${listOfNotNull(r.item.region, r.item.version).joinToString(" · ")}")
                    if (r.otherVersions.isNotEmpty()) Caption(tr("Другие версии этой игры в Vault: ", "Other versions in Vault: ") + r.otherVersions.joinToString { v -> listOfNotNull(v.region, v.version).joinToString(" ").ifBlank { v.title } })
                    Spacer(Modifier.height(8.dp))
                    SvButton(tr("Открыть и описать", "Open and describe"), { vm.open(Route.ItemR(r.item.id)) })
                }
                "error" -> Body(st.error ?: "", color = Red, size = 14.sp)
            }
        }
        Spacer(Modifier.height(16.dp))
        vm.mine?.let { m ->
            m.quota?.let { q ->
                Caption(tr("Твоё место: ${sizeText(m.used)} из ${sizeText(q)}", "Your space: ${sizeText(m.used)} of ${sizeText(q)}"))
                Spacer(Modifier.height(4.dp))
                ProgressLine((m.used.toFloat() / q).coerceIn(0f, 1f), Cyan)
            }
            Spacer(Modifier.height(4.dp))
            Caption(tr("Один файл — до ${sizeText(m.maxFile)}.", "One file: up to ${sizeText(m.maxFile)}."))
        }
    }
}
