package com.svaga.vault

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Login
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: Vm by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        ThemeMode.load(this)
        handle(intent)
        setContent { SvagaTheme { App(vm) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    /** "Find in Svaga Vault" from Svaga Archive: opens the catalogue with the game's title. */
    private fun handle(i: Intent?) {
        if (i?.action == "com.svaga.vault.FIND") {
            i.getStringExtra("q")?.takeIf { it.isNotBlank() }?.let { q ->
                vm.pendingQuery = q
                vm.select(Tab.LIBRARY)
            }
        }
    }
}

@Composable
fun App(vm: Vm) {
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { Updater.check(ctx) }
    Box(Modifier.fillMaxSize().background(Bg)) {
        val me = vm.me
        when {
            !vm.signedIn -> AuthScreen(vm)
            me == null -> Column(Modifier.fillMaxSize().systemBarsPadding()) {
                if (vm.meError != null) ErrorState(vm.meError!!, { vm.refreshMe() }) else LoadingBox(Modifier.fillMaxSize())
            }
            !me.member -> JoinScreen(vm, me)
            else -> Column(Modifier.fillMaxSize().systemBarsPadding()) {
                Box(Modifier.weight(1f)) {
                    when (val top = vm.stack.lastOrNull()) {
                        is Route.ItemR -> ItemScreen(vm, top.id)
                        is Route.CollectionR -> CollectionScreen(vm, top.id)
                        is Route.PlatformR -> LibraryScreen(vm, top.key, top.name)
                        Route.Admin -> AdminScreen(vm)
                        Route.Invites -> InvitesScreen(vm)
                        Route.Settings -> SettingsScreen(vm)
                        null -> when (vm.tab) {
                            Tab.HOME -> HomeScreen(vm)
                            Tab.LIBRARY -> LibraryScreen(vm)
                            Tab.ADD -> AddScreen(vm)
                            Tab.MINE -> MineScreen(vm)
                            Tab.COMMUNITY -> CommunityScreen(vm)
                        }
                    }
                }
                UpdateBanner()
                BottomBar(vm)
            }
        }
        BackHandler(enabled = vm.signedIn && (vm.stack.isNotEmpty() || vm.tab != Tab.HOME)) { if (!vm.back()) vm.select(Tab.HOME) }
        vm.toast?.let { t ->
            LaunchedEffect(t) { delay(2800); vm.toast = null }
            Box(Modifier.fillMaxSize().padding(bottom = 110.dp, start = 20.dp, end = 20.dp), contentAlignment = Alignment.BottomCenter) {
                Text(t, color = Ink, fontSize = 14.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(Panel2).padding(horizontal = 16.dp, vertical = 12.dp))
            }
        }
    }
}

@Composable
private fun BottomBar(vm: Vm) {
    val items = listOf(
        Tab.HOME to (Icons.Filled.Home to tr("Главная", "Home")),
        Tab.LIBRARY to (Icons.AutoMirrored.Filled.LibraryBooks to tr("Каталог", "Catalogue")),
        Tab.ADD to (Icons.Filled.AddCircle to tr("Добавить", "Add")),
        Tab.MINE to (Icons.Filled.Inventory2 to tr("Моё", "Mine")),
        Tab.COMMUNITY to (Icons.Filled.Groups to tr("Сообщество", "Community")),
    )
    Row(Modifier.fillMaxWidth().background(Panel).padding(vertical = 6.dp)) {
        items.forEach { (t, p) ->
            val on = vm.tab == t && vm.stack.isEmpty()
            Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { vm.select(t) }.padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(p.first, null, tint = if (on) Cyan else Muted, modifier = Modifier.size(24.dp))
                Text(p.second, color = if (on) Cyan else Muted, fontSize = 11.sp, maxLines = 1)
            }
        }
    }
}

// ======================= sign in =======================

@Composable
fun AuthScreen(vm: Vm) {
    val scope = rememberCoroutineScope()
    var mode by remember { mutableIntStateOf(0) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val viaArchive = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val d = r.data
        val a = d?.getStringExtra("accessToken")
        val f = d?.getStringExtra("refreshToken")
        if (r.resultCode == Activity.RESULT_OK && !a.isNullOrBlank() && !f.isNullOrBlank()) {
            vm.adopt(a, f, d.getStringExtra("userId"), d.getStringExtra("email"), d.getStringExtra("displayName"))
        } else if (r.resultCode != Activity.RESULT_CANCELED) error = tr("Svaga Archive не смог передать вход", "Svaga Archive couldn't hand over the sign-in")
    }
    Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp)) {
        Spacer(Modifier.height(30.dp))
        Logo(size = 18.sp)
        Spacer(Modifier.height(10.dp))
        Text("🗄️", fontSize = 44.sp)
        Spacer(Modifier.height(10.dp))
        Body(tr("Закрытое хранилище игр сообщества Svaga Games. Вход по аккаунту Svaga ID, участие — по приглашению.",
            "The closed game vault of the Svaga Games community. Sign in with Svaga ID; membership is by invitation."), color = Muted)
        Spacer(Modifier.height(22.dp))
        SvButton(tr("Войти через Svaga Archive", "Sign in with Svaga Archive"), {
            error = null
            try { viaArchive.launch(Intent("com.svaga.archive.AUTHORIZE_EMULATOR").setPackage("com.svaga.archive")) }
            catch (e: ActivityNotFoundException) { error = tr("Svaga Archive не установлен — войди почтой и паролем Svaga ID.", "Svaga Archive isn't installed: sign in with e-mail and password.") }
        }, Modifier.fillMaxWidth(), icon = Icons.Filled.Login)
        Spacer(Modifier.height(18.dp))
        Segmented(listOf(tr("Вход", "Sign in"), tr("Регистрация", "Sign up")), mode, { mode = it; error = null })
        Spacer(Modifier.height(14.dp))
        if (mode == 1) { SvField(name, { name = it.take(40) }, tr("Имя", "Name"), Modifier.fillMaxWidth()); Spacer(Modifier.height(10.dp)) }
        SvField(email, { email = it.take(254) }, tr("Почта", "E-mail"), Modifier.fillMaxWidth(), keyboard = KeyboardType.Email)
        Spacer(Modifier.height(10.dp))
        SvField(password, { password = it.take(128) }, tr("Пароль", "Password"), Modifier.fillMaxWidth(), password = true)
        error?.let { Spacer(Modifier.height(10.dp)); Body(it, color = Red, size = 14.sp) }
        Spacer(Modifier.height(16.dp))
        SvButton(if (mode == 0) tr("Войти", "Sign in") else tr("Создать аккаунт", "Create account"), {
            busy = true; error = null
            scope.launch { error = if (mode == 0) vm.signIn(email, password) else vm.register(email, password, name); busy = false }
        }, Modifier.fillMaxWidth(), kind = BtnKind.Secondary, busy = busy, enabled = email.contains('@') && password.length >= 8)
    }
}

// ======================= not a member yet =======================

@Composable
fun JoinScreen(vm: Vm, me: MeVault) {
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var sent by remember { mutableStateOf(me.requestStatus == "pending") }
    Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp)) {
        Spacer(Modifier.height(24.dp))
        Logo(size = 18.sp)
        Spacer(Modifier.height(16.dp))
        H2(tr("Вход только по приглашению", "Invitation only"))
        Spacer(Modifier.height(8.dp))
        Body(tr("Svaga Vault — закрытое сообщество. Попроси инвайт у участника или подай заявку, если Создатель их открыл.",
            "Svaga Vault is a closed community. Ask a member for an invite, or send a request if the Creator has opened them."), color = Muted)
        Spacer(Modifier.height(18.dp))
        SvField(code, { code = it.uppercase().take(20) }, tr("Код инвайта, например SV-ABCD-EFGH", "Invite code, like SV-ABCD-EFGH"), Modifier.fillMaxWidth())
        error?.let { Spacer(Modifier.height(8.dp)); Body(it, color = Red, size = 14.sp) }
        Spacer(Modifier.height(12.dp))
        SvButton(tr("Войти по инвайту", "Join with the invite"), {
            busy = true; error = null
            scope.launch { error = vm.join(code); busy = false }
        }, Modifier.fillMaxWidth(), busy = busy, enabled = code.length >= 6)
        Spacer(Modifier.height(24.dp))
        when {
            sent -> SvCard(Modifier.fillMaxWidth()) { Body(tr("Заявка отправлена. Создатель рассмотрит её — проверь позже.", "Request sent. The Creator will review it — check back later."), color = Green, size = 14.sp) }
            me.requestStatus == "rejected" -> Caption(tr("Прошлая заявка отклонена. Попроси инвайт у участника.", "Your last request was declined. Ask a member for an invite."))
            me.requestsOpen -> {
                SectionHeader(tr("Заявка", "Request"))
                SvField(msg, { msg = it.take(1000) }, tr("Пара слов о себе и своей коллекции", "A few words about you and your collection"), Modifier.fillMaxWidth(), singleLine = false, minLines = 3)
                Spacer(Modifier.height(10.dp))
                SvButton(tr("Отправить заявку", "Send request"), {
                    vm.io { vm.bg { vm.api.request(msg.trim()) }; sent = true }
                }, Modifier.fillMaxWidth(), kind = BtnKind.Secondary)
            }
            else -> Caption(tr("Сейчас Vault закрыт для заявок — только инвайты.", "Vault is closed to requests right now: invites only."))
        }
        Spacer(Modifier.height(24.dp))
        SvButton(tr("Выйти из Svaga ID", "Sign out"), { vm.signOut() }, kind = BtnKind.Ghost)
    }
}
