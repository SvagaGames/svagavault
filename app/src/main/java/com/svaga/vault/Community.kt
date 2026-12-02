package com.svaga.vault

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.ByteArrayOutputStream

/** Collection photos need the Svaga ID token. */
@Composable
fun AuthImage(id: String, vm: Vm, modifier: Modifier) {
    val ctx = LocalContext.current
    AsyncImage(
        ImageRequest.Builder(ctx).data(photoUrl(id)).addHeader("authorization", "Bearer ${vm.api.token ?: ""}").crossfade(true).build(),
        null, contentScale = ContentScale.Crop, modifier = modifier.clip(RoundedCornerShape(12.dp)).background(Panel2),
    )
}

// ======================= mine =======================

@Composable
fun MineScreen(vm: Vm) {
    var tab by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { vm.loadMine() }
    val m = vm.mine
    val me = vm.me
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                H1(tr("Моё", "Mine"), Modifier.weight(1f))
                if (me?.invitesLeft == null || (me.invitesLeft ?: 0) > 0 || me.canManage) IconBtn(Icons.Filled.CardGiftcard, { vm.open(Route.Invites) }, tint = Amber)
                Spacer(Modifier.width(8.dp))
                IconBtn(Icons.Filled.Settings, { vm.open(Route.Settings) })
            }
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(vm.api.userId ?: "", 0, vm.api.name ?: "?", 48.dp, ring = true)
                Spacer(Modifier.width(12.dp))
                Column {
                    Body(vm.api.name ?: vm.api.email ?: "", weight = FontWeight.SemiBold)
                    Caption(roleName(me?.role) + if (me?.canDownload == true) tr(" · скачивание открыто", " · downloads allowed") else "")
                }
            }
            Spacer(Modifier.height(10.dp))
            UnderlineTabs(listOf(tr("Загрузки", "Uploads"), tr("Скачанные", "Downloaded"), tr("Избранное", "Favourites")), tab, { tab = it },
                badges = listOf(m?.uploads?.size ?: 0, 0, 0))
            Spacer(Modifier.height(6.dp))
        }
        if (m == null) item { LoadingBox(Modifier.fillMaxWidth().height(160.dp)) }
        else {
            val list = when (tab) { 0 -> m.uploads; 1 -> m.downloads; else -> m.favorites }
            if (tab == 0) item {
                val shared = m.uploads.count { it.isOpen }
                val pending = m.uploads.count { it.status == "pending" }
                Caption(tr("В личной коллекции ${m.uploads.size - shared}, в открытой библиотеке $shared, на проверке $pending.",
                    "Personal ${m.uploads.size - shared}, open $shared, in review $pending."), Modifier.padding(horizontal = 16.dp))
            }
            if (list.isEmpty()) item { EmptyState(when (tab) { 0 -> tr("Ты ещё ничего не добавил", "Nothing added yet"); 1 -> tr("Скачанных нет", "No downloads"); else -> tr("Избранного нет", "No favourites") },
                action = if (tab == 0) tr("Добавить", "Add") else null, onAction = { vm.select(Tab.ADD) }) }
            items(list, key = { "$tab" + it.id }) { ItemRow(it, vm) }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

// ======================= community =======================

@Composable
fun CommunityScreen(vm: Vm) {
    var tab by remember { mutableIntStateOf(0) }
    var members by remember { mutableStateOf<List<Member>?>(null) }
    var activity by remember { mutableStateOf<List<Activity>?>(null) }
    var collections by remember { mutableStateOf<List<Collection>?>(null) }
    var creating by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(tab, tick) {
        runCatching {
            when (tab) {
                0 -> activity = vm.bg { vm.api.activity() }
                1 -> collections = vm.bg { vm.api.collections() }
                else -> members = vm.bg { vm.api.members() }
            }
        }.onFailure { vm.toast = vm.errorText(it) }
    }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.fillMaxWidth().padding(16.dp)) { H1(tr("Сообщество", "Community")) }
            UnderlineTabs(listOf(tr("Активность", "Activity"), tr("Коллекции", "Collections"), tr("Участники", "Members")), tab, { tab = it })
            Spacer(Modifier.height(6.dp))
        }
        when (tab) {
            0 -> {
                val a = activity
                if (a == null) item { LoadingBox(Modifier.fillMaxWidth().height(160.dp)) }
                else items(a, key = { it.kind + it.at + (it.itemId ?: it.collectionId ?: it.user.id) }) { x ->
                    Row(Modifier.fillMaxWidth().clickable {
                        when { x.itemId != null -> vm.open(Route.ItemR(x.itemId)); x.collectionId != null -> vm.open(Route.CollectionR(x.collectionId)) }
                    }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(x.user.id, x.user.avatarVersion, x.user.name, 36.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Body(x.user.name + " " + when (x.kind) {
                                "shared" -> tr("пополнил открытую библиотеку", "added to the open library")
                                "joined" -> tr("вступил в Vault", "joined Vault")
                                else -> tr("собрал коллекцию", "made a collection")
                            }, size = 14.sp)
                            x.title?.let { t -> Caption(t + (x.platformName?.let { p -> " · $p" } ?: ""), maxLines = 1) }
                        }
                        Caption(ago(x.at))
                    }
                }
            }
            1 -> {
                item {
                    Caption(tr("Списки игр, фото картриджей, дисков и коробок, рекомендации. Файлы через коллекции не раздаются.",
                        "Game lists, photos of cartridges, discs and boxes, recommendations. Collections never share files."), Modifier.padding(horizontal = 16.dp))
                    Spacer(Modifier.height(8.dp))
                    SvButton(tr("Новая коллекция", "New collection"), { creating = true }, Modifier.padding(horizontal = 16.dp), icon = Icons.Filled.Add, kind = BtnKind.Secondary)
                    Spacer(Modifier.height(8.dp))
                }
                val c = collections
                if (c == null) item { LoadingBox(Modifier.fillMaxWidth().height(160.dp)) }
                else items(c, key = { it.id }) { x ->
                    Row(Modifier.fillMaxWidth().clickable { vm.open(Route.CollectionR(x.id)) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (x.cover != null) AuthImage(x.cover, vm, Modifier.size(56.dp)) else Box(Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(Panel2), contentAlignment = Alignment.Center) { Text("🗂️", fontSize = 24.sp) }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Body(x.title, weight = FontWeight.SemiBold, maxLines = 1)
                            Caption(x.owner.name + " · ${x.count}", maxLines = 1)
                        }
                    }
                }
            }
            else -> {
                val m = members
                if (m == null) item { LoadingBox(Modifier.fillMaxWidth().height(160.dp)) }
                else items(m, key = { it.id }) { x ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(x.id, x.avatarVersion, x.name, 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Body(x.name, weight = FontWeight.SemiBold, maxLines = 1)
                            Caption(roleName(x.role) + tr(" · файлов ${x.uploads}, в открытой ${x.shared}", " · files ${x.uploads}, open ${x.shared}"))
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
    if (creating) {
        var title by remember { mutableStateOf("") }
        var about by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { creating = false }, containerColor = Panel,
            title = { Text(tr("Новая коллекция", "New collection"), color = Ink) },
            text = {
                Column {
                    SvField(title, { title = it.take(100) }, tr("Название, например «Мои картриджи Dendy»", "Title, like \"My Dendy carts\""), Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    SvField(about, { about = it.take(2000) }, tr("Описание", "Description"), Modifier.fillMaxWidth(), singleLine = false, minLines = 2)
                }
            },
            confirmButton = {
                TextButton({
                    creating = false
                    vm.io { val id = vm.bg { vm.api.newCollection(title.trim(), about.trim()) }; tick++; vm.open(Route.CollectionR(id)) }
                }, enabled = title.isNotBlank()) { Text(tr("Создать", "Create"), color = Cyan) }
            },
            dismissButton = { TextButton({ creating = false }) { Text(tr("Отмена", "Cancel"), color = Muted) } })
    }
}

/** Shrinks a gallery photo to a JPEG under 600 KB. */
private fun shrink(ctx: android.content.Context, uri: Uri): ByteArray {
    val src = ctx.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it) } ?: throw java.io.IOException("not an image")
    var side = 1600
    var q = 85
    while (true) {
        val k = minOf(1f, side.toFloat() / maxOf(src.width, src.height))
        val b = Bitmap.createScaledBitmap(src, (src.width * k).toInt().coerceAtLeast(1), (src.height * k).toInt().coerceAtLeast(1), true)
        val out = ByteArrayOutputStream()
        b.compress(Bitmap.CompressFormat.JPEG, q, out)
        if (out.size() <= 580 * 1024 || side <= 400) return out.toByteArray()
        if (q > 60) q -= 10 else side = side * 3 / 4
    }
}

@Composable
fun CollectionScreen(vm: Vm, id: String) {
    val ctx = LocalContext.current
    var data by remember(id) { mutableStateOf<Triple<Collection, Boolean, List<Entry>>?>(null) }
    var tick by remember(id) { mutableIntStateOf(0) }
    var adding by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    LaunchedEffect(id, tick) { try { data = vm.bg { vm.api.collection(id) } } catch (e: Exception) { vm.toast = vm.errorText(e) } }
    val d = data
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            TopBar(d?.first?.title ?: "", { vm.back() }, subtitle = d?.first?.owner?.name, actions = {
                if (d?.second == true) IconBtn(Icons.Filled.Delete, { confirm = true }, tint = Red)
            })
            d?.first?.description?.let { Body(it, Modifier.padding(horizontal = 16.dp), size = 14.sp, color = Muted) }
            if (d?.second == true) {
                Spacer(Modifier.height(8.dp))
                SvButton(tr("Добавить запись", "Add an entry"), { adding = true }, Modifier.padding(horizontal = 16.dp), icon = Icons.Filled.AddAPhoto, kind = BtnKind.Secondary)
            }
            Spacer(Modifier.height(8.dp))
        }
        if (d == null) item { LoadingBox(Modifier.fillMaxWidth().height(160.dp)) }
        else if (d.third.isEmpty()) item { EmptyState(tr("Пока пусто", "Empty so far")) }
        else items(d.third, key = { it.id }) { e ->
            SvCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp), padding = 12.dp) {
                e.photo?.let { AuthImage(it, vm, Modifier.fillMaxWidth().height(220.dp)); Spacer(Modifier.height(8.dp)) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Body(e.title, Modifier.weight(1f), weight = FontWeight.SemiBold)
                    if (d.second) Text(tr("убрать", "remove"), color = Red, fontSize = 12.sp, modifier = Modifier.clickable {
                        vm.io { vm.bg { vm.api.deleteEntry(id, e.id) }; tick++ }
                    }.padding(4.dp))
                }
                e.platformName?.let { Caption(it) }
                e.note?.let { Spacer(Modifier.height(4.dp)); Body(it, size = 14.sp) }
                e.itemId?.let { iid -> Spacer(Modifier.height(6.dp)); Text(tr("Открыть файл в Vault →", "Open the file in Vault →"), color = Cyan, fontSize = 13.sp, modifier = Modifier.clickable { vm.open(Route.ItemR(iid)) }) }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
    if (adding) {
        var title by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        var photo by remember { mutableStateOf<String?>(null) }
        var busy by remember { mutableStateOf(false) }
        var link by remember { mutableStateOf<Item?>(null) }
        val scope = rememberCoroutineScope()
        val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) {
                busy = true
                scope.launch {
                    try { photo = vm.bg { vm.api.uploadPhoto(shrink(ctx, uri)) } } catch (e: Exception) { vm.toast = vm.errorText(e) }
                    busy = false
                }
            }
        }
        AlertDialog(onDismissRequest = { adding = false }, containerColor = Panel,
            title = { Text(tr("Запись в коллекции", "Collection entry"), color = Ink) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SvField(title, { title = it.take(200) }, tr("Игра", "Game"), Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    SvField(note, { note = it.take(2000) }, tr("Заметка: состояние, комплект, история", "Note: condition, completeness, story"), Modifier.fillMaxWidth(), singleLine = false, minLines = 2)
                    Spacer(Modifier.height(8.dp))
                    if (photo != null) AuthImage(photo!!, vm, Modifier.fillMaxWidth().height(160.dp))
                    SvButton(if (photo == null) tr("Фото картриджа или коробки", "Photo of the cart or box") else tr("Другое фото", "Another photo"),
                        { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, kind = BtnKind.Secondary, busy = busy, icon = Icons.Filled.Photo)
                    vm.mine?.uploads?.takeIf { it.isNotEmpty() }?.let { ups ->
                        Spacer(Modifier.height(8.dp))
                        Caption(tr("Связать с файлом из своих загрузок (необязательно):", "Link to one of your uploads (optional):"))
                        ups.take(20).forEach { u ->
                            Text((if (link?.id == u.id) "✅ " else "▫️ ") + u.title + " · " + u.platformName, color = Ink, fontSize = 13.sp, maxLines = 1,
                                modifier = Modifier.fillMaxWidth().clickable { link = if (link?.id == u.id) null else u; if (title.isBlank()) title = u.title }.padding(vertical = 4.dp))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton({
                    adding = false
                    vm.io { vm.bg { vm.api.addEntry(id, title.trim(), note.trim(), photo, link?.platform, link?.id) }; tick++ }
                }, enabled = (title.isNotBlank() || link != null) && !busy) { Text(tr("Добавить", "Add"), color = Cyan) }
            },
            dismissButton = { TextButton({ adding = false }) { Text(tr("Отмена", "Cancel"), color = Muted) } })
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, containerColor = Panel,
        title = { Text(tr("Удалить коллекцию?", "Delete the collection?"), color = Ink) },
        confirmButton = { TextButton({ confirm = false; vm.io { vm.bg { vm.api.deleteCollection(id) }; vm.back() } }) { Text(tr("Удалить", "Delete"), color = Red) } },
        dismissButton = { TextButton({ confirm = false }) { Text(tr("Отмена", "Cancel"), color = Muted) } })
}

// ======================= invites =======================

@Composable
fun InvitesScreen(vm: Vm) {
    val ctx = LocalContext.current
    var data by remember { mutableStateOf<Pair<Int?, List<Invite>>?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var role by remember { mutableStateOf("newbie") }
    LaunchedEffect(tick) { try { data = vm.bg { vm.api.invites() } } catch (e: Exception) { vm.toast = vm.errorText(e) } }
    val manage = vm.me?.canManage == true
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            TopBar(tr("Инвайты", "Invites"), { vm.back() })
            Column(Modifier.padding(horizontal = 16.dp)) {
                Body(if (manage) tr("Ты можешь приглашать без ограничений и сразу назначать роль.", "You can invite without limits and set the role right away.")
                    else tr("Осталось приглашений: ${data?.first ?: 0}. Новые участники получают свои, когда их первый файл примут в открытую библиотеку.",
                        "Invites left: ${data?.first ?: 0}. Newcomers get their own once their first file is accepted to the open library."), color = Muted, size = 14.sp)
                if (manage) {
                    Spacer(Modifier.height(8.dp))
                    Segmented(listOf(roleName("newbie"), roleName("member"), roleName("moderator")), listOf("newbie", "member", "moderator").indexOf(role), { role = listOf("newbie", "member", "moderator")[it] })
                }
                Spacer(Modifier.height(10.dp))
                SvButton(tr("Создать инвайт", "Create an invite"), {
                    vm.io {
                        val code = vm.bg { vm.api.newInvite(if (manage) role else null) }
                        tick++
                        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,
                            tr("Приглашение в Svaga Vault: $code\nСкачай приложение: ${Config.SITE}", "Svaga Vault invite: $code\nGet the app: ${Config.SITE}")), null))
                    }
                }, Modifier.fillMaxWidth(), enabled = manage || (data?.first ?: 0) > 0, icon = Icons.Filled.Share)
                Spacer(Modifier.height(12.dp))
            }
        }
        items(data?.second ?: emptyList(), key = { it.code }) { x ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(x.code, color = Ink, fontFamily = FontFamily.Monospace, fontSize = 15.sp)
                    Caption(roleName(x.role) + " · " + (x.usedBy?.let { tr("использовал $it", "used by $it") } ?: tr("свободен 30 дней", "valid 30 days")))
                }
                if (x.usedBy == null) Text(tr("отозвать", "revoke"), color = Red, fontSize = 12.sp, modifier = Modifier.clickable { vm.io { vm.bg { vm.api.deleteInvite(x.code) }; tick++ } }.padding(6.dp))
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

// ======================= admin panel =======================

@Composable
fun AdminScreen(vm: Vm) {
    val me = vm.me
    var tab by remember { mutableIntStateOf(0) }
    var tick by remember { mutableIntStateOf(0) }
    var queue by remember { mutableStateOf<List<Item>?>(null) }
    var members by remember { mutableStateOf<List<AdminMember>?>(null) }
    var requests by remember { mutableStateOf<List<Request>?>(null) }
    var settings by remember { mutableStateOf<AdminSettings?>(null) }
    val tabs = buildList {
        add(tr("Проверка", "Review")); add(tr("Участники", "Members"))
        if (me?.canManage == true) { add(tr("Заявки", "Requests")); add(tr("Настройки", "Settings")) }
    }
    LaunchedEffect(tab, tick) {
        runCatching {
            when (tab) {
                0 -> queue = vm.bg { vm.api.queue() }
                1 -> members = vm.bg { vm.api.adminMembers() }
                2 -> requests = vm.bg { vm.api.requests() }
                else -> settings = vm.bg { vm.api.adminSettings() }
            }
        }.onFailure { vm.toast = vm.errorText(it) }
    }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            TopBar(tr("Админ-панель", "Admin panel"), { vm.back() }, subtitle = roleName(me?.role))
            UnderlineTabs(tabs, tab, { tab = it }, badges = listOf(queue?.size ?: 0, 0, requests?.size ?: 0, 0).take(tabs.size))
            Spacer(Modifier.height(8.dp))
        }
        when (tab) {
            0 -> {
                item { Caption(tr("Принимай только то, что можно раздавать: homebrew, общественное достояние, открытая лицензия, разрешение правообладателя.",
                    "Accept only what may be shared: homebrew, public domain, open licence, rights holder's permission."), Modifier.padding(horizontal = 16.dp)) }
                val q = queue
                if (q == null) item { LoadingBox(Modifier.fillMaxWidth().height(120.dp)) }
                else if (q.isEmpty()) item { EmptyState(tr("Очередь пуста", "The queue is empty")) }
                else items(q, key = { it.id }) { x ->
                    SvCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp), padding = 12.dp, onClick = { vm.open(Route.ItemR(x.id)) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) { PlatformTag(x.platform, x.platformName); Spacer(Modifier.width(8.dp)); Caption(x.owner.name) }
                        Spacer(Modifier.height(4.dp))
                        Body(x.title + listOfNotNull(x.region, x.version).joinToString(" · ", prefix = " (", postfix = ")").takeIf { x.region != null || x.version != null }.orEmpty(), weight = FontWeight.SemiBold)
                        Caption("⚖️ " + licenseName(x.license) + (x.licenseNote?.let { " — $it" } ?: ""), maxLines = 4)
                        Caption("CRC32 ${x.crc32} · ${sizeText(x.size)}")
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SvButton(tr("Принять", "Accept"), { vm.io { vm.bg { vm.api.approve(x.id) }; tick++ } }, Modifier.weight(1f))
                            SvButton(tr("Отклонить", "Decline"), { vm.io { vm.bg { vm.api.reject(x.id, tr("Нет подтверждения, что файл можно раздавать", "No proof the file may be shared")) }; tick++ } }, Modifier.weight(1f), kind = BtnKind.Danger)
                        }
                    }
                }
            }
            1 -> {
                val m = members
                if (m == null) item { LoadingBox(Modifier.fillMaxWidth().height(120.dp)) }
                else items(m, key = { it.id }) { x -> AdminMemberRow(vm, x) { tick++ } }
            }
            2 -> {
                val r = requests
                if (r == null) item { LoadingBox(Modifier.fillMaxWidth().height(120.dp)) }
                else if (r.isEmpty()) item { EmptyState(tr("Заявок нет", "No requests")) }
                else items(r, key = { it.id }) { x ->
                    SvCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp), padding = 12.dp) {
                        Body(x.name, weight = FontWeight.SemiBold); Caption(x.email + tr(" · игр в Archive: ${x.games}", " · games in Archive: ${x.games}"))
                        x.message?.let { Spacer(Modifier.height(4.dp)); Body(it, size = 14.sp) }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SvButton(tr("Принять", "Accept"), { vm.io { vm.bg { vm.api.decide(x.id, true) }; tick++ } }, Modifier.weight(1f))
                            SvButton(tr("Отклонить", "Decline"), { vm.io { vm.bg { vm.api.decide(x.id, false) }; tick++ } }, Modifier.weight(1f), kind = BtnKind.Ghost)
                        }
                    }
                }
            }
            else -> {
                val s = settings
                if (s == null) item { LoadingBox(Modifier.fillMaxWidth().height(120.dp)) }
                else item {
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Body(tr("Принимать заявки", "Accept requests"), weight = FontWeight.SemiBold)
                                Caption(tr("Выключено — вступить можно только по инвайту.", "Off: joining is by invite only."))
                            }
                            Switch(s.requestsOpen, { on -> vm.io { vm.bg { vm.api.saveSettings(on, null) }; tick++ } }, colors = SwitchDefaults.colors(checkedTrackColor = Cyan))
                        }
                        Spacer(Modifier.height(12.dp))
                        Body(tr("Инвайтов новому участнику: ${s.memberInvites}", "Invites per new member: ${s.memberInvites}"), weight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(0, 1, 3, 5, 10).forEach { n -> SvChip("$n", s.memberInvites == n, { vm.io { vm.bg { vm.api.saveSettings(null, n) }; tick++ } }) }
                        }
                        Spacer(Modifier.height(16.dp))
                        SectionHeader(tr("Хранилище — Яндекс Диск", "Storage: Yandex Disk"))
                        s.storage?.let { st ->
                            if (!st.configured) Body(tr("Диск не подключён: на сервере нужен токен (set-keys.sh).", "The Disk isn't connected: the server needs a token (set-keys.sh)."), color = Red, size = 14.sp)
                            Caption(tr("Файлов: ${st.files}, объём ${sizeText(st.bytes)}", "Files: ${st.files}, ${sizeText(st.bytes)}"))
                            if (st.free != null && st.total != null) {
                                Caption(tr("Свободно на Диске: ${sizeText(st.free)} из ${sizeText(st.total)}", "Free on the Disk: ${sizeText(st.free)} of ${sizeText(st.total)}"))
                                ProgressLine(1f - st.free.toFloat() / st.total, Cyan)
                            }
                            Caption(tr("Файл до ${sizeText(st.maxFile)}, на участника ${sizeText(st.userQuota)}", "File up to ${sizeText(st.maxFile)}, per member ${sizeText(st.userQuota)}"))
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun AdminMemberRow(vm: Vm, x: AdminMember, changed: () -> Unit) {
    val me = vm.me
    var menu by remember { mutableStateOf(false) }
    SvCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Body(x.name + if (x.banned) tr(" (исключён)", " (removed)") else "", weight = FontWeight.SemiBold, maxLines = 1)
                Caption(roleName(x.role) + " · " + x.email, maxLines = 1)
                Caption(tr("файлов ${x.uploads} · ${sizeText(x.used)}", "files ${x.uploads} · ${sizeText(x.used)}"))
            }
            if (x.role !in setOf("creator", "admin", "moderator")) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Switch(x.canDownload, { on -> vm.io { vm.bg { vm.api.allowDownload(x.id, on) }; changed() } }, colors = SwitchDefaults.colors(checkedTrackColor = Green))
                Text(tr("скачивание", "downloads"), color = Muted, fontSize = 10.sp)
            }
        }
        if (me?.canManage == true && x.role != "creator" && x.id != vm.api.userId) {
            Spacer(Modifier.height(6.dp))
            Text(tr("роль и доступ ›", "role and access ›"), color = Cyan, fontSize = 13.sp, modifier = Modifier.clickable { menu = true })
        }
    }
    if (menu) AlertDialog(onDismissRequest = { menu = false }, containerColor = Panel,
        title = { Text(x.name, color = Ink) },
        text = {
            Column {
                listOf("admin", "moderator", "member", "newbie").filter { it != "admin" || me?.role == "creator" }.forEach { r ->
                    Text((if (x.role == r) "🔘 " else "⚪ ") + roleName(r), color = Ink, fontSize = 15.sp, modifier = Modifier.fillMaxWidth().clickable {
                        menu = false; vm.io { vm.bg { vm.api.setMember(x.id, JSONObject().put("role", r)) }; changed() }
                    }.padding(vertical = 8.dp))
                }
                Spacer(Modifier.height(6.dp))
                Text(if (x.banned) tr("Вернуть в Vault", "Bring back") else tr("Исключить из Vault", "Remove from Vault"), color = Red, fontSize = 15.sp,
                    modifier = Modifier.fillMaxWidth().clickable { menu = false; vm.io { vm.bg { vm.api.setMember(x.id, JSONObject().put("banned", !x.banned)) }; changed() } }.padding(vertical = 8.dp))
            }
        },
        confirmButton = { TextButton({ menu = false }) { Text(tr("Закрыть", "Close"), color = Muted) } })
}

// ======================= settings =======================

@Composable
fun SettingsScreen(vm: Vm) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    fun openUrl(u: String) = runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        TopBar(tr("Настройки", "Settings"), { vm.back() })
        SectionHeader(tr("Оформление", "Look"), Modifier.padding(horizontal = 16.dp))
        Segmented(listOf(tr("Как в системе", "System"), tr("Тёмная", "Dark"), tr("Светлая", "Light")),
            listOf("system", "dark", "light").indexOf(ThemeMode.code).coerceAtLeast(0), { ThemeMode.save(ctx, listOf("system", "dark", "light")[it]) }, Modifier.padding(horizontal = 16.dp))
        Spacer(Modifier.height(16.dp))
        SettingRow(Icons.Filled.AlternateEmail, vm.api.email ?: "", subtitle = roleName(vm.me?.role))
        SettingRow(Icons.Filled.FolderOpen, tr("Скачанные файлы на телефоне", "Downloaded files on the phone"),
            value = sizeText(vm.downloadsDir().listFiles()?.sumOf { it.length() } ?: 0L),
            onClick = { vm.downloadsDir().listFiles()?.forEach { it.delete() }; vm.toast = tr("Скачанные файлы удалены с телефона", "Downloaded files removed from the phone") },
            subtitle = tr("Нажми, чтобы очистить", "Tap to clear"))
        SettingRow(Icons.AutoMirrored.Filled.Logout, tr("Выйти", "Sign out"), tint = Red, onClick = { vm.signOut() })
        Spacer(Modifier.height(16.dp))
        SettingRow(Icons.Filled.Info, Config.APP, value = BuildConfig.VERSION_NAME)
        if (Updater.selfUpdating) SettingRow(Icons.Filled.SystemUpdate, tr("Проверить обновления", "Check for updates"),
            subtitle = when { Updater.checking -> tr("Проверяю…", "Checking…"); Updater.offer != null -> tr("Есть версия ${Updater.offer!!.version}", "Version ${Updater.offer!!.version} is out"); Updater.upToDate -> tr("Установлена последняя версия", "Up to date"); else -> null },
            onClick = { scope.launch { Updater.check(ctx, manual = true) } })
        SettingRow(Icons.Filled.PrivacyTip, tr("Политика конфиденциальности", "Privacy policy"), onClick = { openUrl(Config.PRIVACY) })
        SettingRow(Icons.Filled.Gavel, tr("Правила Vault", "Vault rules"), onClick = { openUrl(Config.SITE + "#rules") })
        Spacer(Modifier.height(24.dp))
    }
}
