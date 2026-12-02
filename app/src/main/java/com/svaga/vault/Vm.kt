package com.svaga.vault

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

enum class Tab { HOME, LIBRARY, ADD, MINE, COMMUNITY }

sealed class Route {
    data class ItemR(val id: String) : Route()
    data class CollectionR(val id: String) : Route()
    data class PlatformR(val key: String, val name: String) : Route()
    data object Admin : Route()
    data object Invites : Route()
    data object Settings : Route()
}

/** The upload in progress on the Add tab. */
data class AddState(
    val name: String, val size: Long, val stage: String, val progress: Float = 0f,
    val result: Uploaded? = null, val existing: Item? = null, val error: String? = null,
)

private class Hashes(val sha256: String, val md5: String, val crc32: String, val head: ByteArray, val size: Long)
private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

class Vm(app: Application) : AndroidViewModel(app) {
    val api = Api(app)
    private val ctx = app

    var signedIn by mutableStateOf(api.signedIn)
        private set
    var me by mutableStateOf<MeVault?>(null)
        private set
    var meError by mutableStateOf<String?>(null)
        private set
    var tab by mutableStateOf(Tab.HOME)
    val stack = mutableStateListOf<Route>()
    var toast by mutableStateOf<String?>(null)
    var home by mutableStateOf<Home?>(null)
        private set
    var mine by mutableStateOf<Mine?>(null)
        private set
    var add by mutableStateOf<AddState?>(null)
    /** Search text handed over by Svaga Archive ("Find in Svaga Vault"). */
    var pendingQuery by mutableStateOf<String?>(null)
    val downloading = mutableStateMapOf<String, Float>()

    fun open(r: Route) { stack.add(r) }
    fun back(): Boolean = if (stack.isNotEmpty()) { stack.removeAt(stack.lastIndex); true } else false
    fun select(t: Tab) { stack.clear(); tab = t }

    fun errorText(e: Throwable): String = when ((e as? ApiError)?.code) {
        "invalid_credentials" -> tr("Неверная почта или пароль", "Wrong e-mail or password")
        "email_taken" -> tr("Эта почта уже зарегистрирована", "This e-mail is already registered")
        "invalid_password" -> tr("Пароль — от 8 символов", "The password needs 8+ characters")
        "not_member" -> tr("Ты пока не участник Svaga Vault", "You're not a Svaga Vault member yet")
        "invite_not_found" -> tr("Инвайт не найден, уже использован или истёк", "The invite is unknown, used or expired")
        "invalid_code" -> tr("Проверь код инвайта", "Check the invite code")
        "requests_closed" -> tr("Заявки сейчас закрыты — нужен инвайт", "Requests are closed: you need an invite")
        "download_not_allowed" -> tr("Скачивание из открытой библиотеки разрешает Создатель или модератор", "Downloads from the open library need the Creator's or a moderator's permission")
        "personal_file" -> tr("Это чужая личная копия — её скачивает только владелец", "This is someone's personal copy: only its owner can download it")
        "storage_not_configured" -> tr("Хранилище ещё не подключено на сервере", "Storage isn't connected on the server yet")
        "file_too_large" -> tr("Файл слишком большой", "The file is too large")
        "quota_exceeded" -> tr("Личное место закончилось", "Your storage is full")
        "storage_full" -> tr("На сервере закончилось место", "The server is out of space")
        "archive_not_supported" -> tr("Распакуй архив и загрузи сам файл игры", "Unpack the archive and upload the game file itself")
        "unknown_format" -> tr("Не удалось определить платформу файла", "Couldn't tell the file's platform")
        "already_open" -> tr("Этот файл уже есть в открытой библиотеке", "This file is already in the open library")
        "note_required" -> tr("Укажи, откуда разрешение или лицензия", "Say where the permission or licence comes from")
        "hash_mismatch" -> tr("Файл скачался с ошибкой, попробуй ещё раз", "The download was corrupted, try again")
        "forbidden" -> tr("Недостаточно прав", "Not allowed")
        else -> when {
            e is ApiError && e.status == 429 -> tr("Слишком часто, подожди минуту", "Too many requests, wait a minute")
            e is java.io.IOException -> tr("Нет связи с сервером", "No connection to the server")
            else -> tr("Что-то пошло не так", "Something went wrong")
        }
    }

    fun io(block: suspend () -> Unit) {
        viewModelScope.launch { try { block() } catch (e: Exception) { toast = errorText(e) } }
    }
    suspend fun <T> bg(f: () -> T): T = withContext(Dispatchers.IO) { f() }

    init { if (signedIn) refreshMe() }

    fun refreshMe() {
        viewModelScope.launch {
            try {
                me = bg { api.me() }
                meError = null
                if (me?.member == true) { loadHome(); loadMine() }
            } catch (e: Exception) {
                if (e is ApiError && e.status == 401) { signedIn = false; return@launch }
                meError = errorText(e)
            }
        }
    }

    fun loadHome() = io { home = bg { api.home() } }
    fun loadMine() = io { mine = bg { api.mine() } }

    // ---------------- account ----------------

    suspend fun signIn(email: String, password: String): String? = try { bg { api.signIn(email, password) }; after(); null } catch (e: Exception) { errorText(e) }
    suspend fun register(email: String, password: String, name: String): String? = try { bg { api.register(email, password, name) }; after(); null } catch (e: Exception) { errorText(e) }
    fun adopt(access: String, refresh: String, uid: String?, email: String?, name: String?) { api.adopt(access, refresh, uid, email, name); after() }
    private fun after() { signedIn = true; stack.clear(); tab = Tab.HOME; refreshMe() }
    fun signOut() = viewModelScope.launch {
        bg { api.signOut() }
        signedIn = false; me = null; home = null; mine = null; stack.clear()
    }

    suspend fun join(code: String): String? = try { bg { api.join(code) }; refreshMe(); null } catch (e: Exception) { errorText(e) }

    // ---------------- files on the phone ----------------

    fun downloadsDir(): File = File(ctx.filesDir, "downloads").apply { mkdirs() }
    fun localFile(it: Item): File = File(downloadsDir(), (it.filename ?: "${it.title}.${it.ext ?: "bin"}").replace(Regex("[\\\\/:*?\"<>|]"), "_"))
    fun isDownloaded(it: Item): Boolean = localFile(it).let { f -> f.exists() && f.length() == it.size }

    fun download(it: Item, done: (File) -> Unit = {}) {
        if (downloading.containsKey(it.id)) return
        downloading[it.id] = 0f
        viewModelScope.launch {
            try {
                val f = localFile(it)
                bg { api.download(it, f) { p -> viewModelScope.launch { downloading[it.id] = p } } }
                toast = tr("Скачано: ", "Downloaded: ") + it.title
                loadMine()
                done(f)
            } catch (e: Exception) {
                toast = errorText(e)
            } finally {
                downloading.remove(it.id)
            }
        }
    }

    // ---------------- adding a file ----------------

    fun startAdd(uri: Uri) {
        val cr = ctx.contentResolver
        var name = "game.bin"
        var size = -1L
        cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                name = c.getString(0) ?: name
                size = if (c.isNull(1)) -1 else c.getLong(1)
            }
        }
        val st = AddState(name, size, "hash")
        add = st
        viewModelScope.launch {
            try {
                val h = bg {
                    val sha = MessageDigest.getInstance("SHA-256")
                    val md5 = MessageDigest.getInstance("MD5")
                    val crc = java.util.zip.CRC32()
                    val head = java.io.ByteArrayOutputStream()
                    var n = 0L
                    cr.openInputStream(uri)!!.use { inp ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val r = inp.read(buf)
                            if (r < 0) break
                            sha.update(buf, 0, r); md5.update(buf, 0, r); crc.update(buf, 0, r)
                            if (head.size() < 512) head.write(buf, 0, minOf(r, 512 - head.size()))
                            n += r
                            if (size > 0) { val p = n.toFloat() / size; viewModelScope.launch { add = add?.copy(progress = p) } }
                        }
                    }
                    Hashes(sha.digest().hex(), md5.digest().hex(), "%08x".format(crc.value), head.toByteArray(), n)
                }
                val sha = h.sha256
                val real = h.size
                add = add?.copy(size = real, stage = "check")
                val chk = bg { api.check(sha) }
                val known = chk.mine ?: chk.open
                if (known != null) {
                    add = add?.copy(stage = "exists", existing = known)
                    return@launch
                }
                add = add?.copy(stage = "upload", progress = 0f)
                val res = bg {
                    api.upload(name, real, h.sha256, h.md5, h.crc32, h.head, { cr.openInputStream(uri)!! }) { p -> viewModelScope.launch { add = add?.copy(progress = p) } }
                }
                add = add?.copy(stage = "done", result = res)
                loadMine()
            } catch (e: Exception) {
                add = add?.copy(stage = "error", error = errorText(e))
            }
        }
    }
}
