package com.svaga.vault

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

const val BASE_URL = "https://45-151-106-142.sslip.io:8443"

fun avatarUrl(userId: String, version: Int) = "$BASE_URL/v1/users/$userId/avatar?v=$version"
fun photoUrl(id: String) = "$BASE_URL/v1/vault/photos/$id"

class ApiError(val status: Int, val code: String) : Exception(code)

data class Owner(val id: String, val name: String, val avatarVersion: Int)
data class Item(
    val id: String, val title: String, val platform: String, val platformName: String, val region: String?, val version: String?,
    val filename: String?, val kind: String, val status: String, val license: String?, val licenseNote: String?, val rejectReason: String?,
    val description: String?, val developer: String?, val genre: String?, val year: Int?, val size: Long, val sha256: String,
    val md5: String?, val crc32: String?, val ext: String?, val downloads: Int, val favorites: Int, val owner: Owner, val mine: Boolean,
    val createdAt: String?, val similar: List<Brief> = emptyList(),
) {
    val isOpen get() = kind == "open" && status == "approved"
}
data class Brief(val id: String, val title: String, val region: String?, val version: String?)
data class ItemPage(val item: Item, val favorite: Boolean, val versions: List<Brief>, val canModerate: Boolean, val canDownload: Boolean, val blocked: String?)
data class PlatformCount(val key: String, val name: String, val count: Int)
data class Home(
    val fresh: List<Item>, val popular: List<Item>, val recommended: List<Item>, val platforms: List<PlatformCount>,
    val open: Int, val members: Int, val mine: Int, val pending: Int,
)
data class Mine(val uploads: List<Item>, val downloads: List<Item>, val favorites: List<Item>, val used: Long, val quota: Long?, val maxFile: Long)
data class MeVault(val member: Boolean, val role: String?, val invitesLeft: Int?, val canModerate: Boolean, val canManage: Boolean, val requestsOpen: Boolean, val requestStatus: String?, val canDownload: Boolean)
data class Member(val id: String, val name: String, val avatarVersion: Int, val role: String, val shared: Int, val uploads: Int, val joinedAt: String?)
data class Activity(val kind: String, val at: String, val user: Owner, val itemId: String?, val title: String?, val platformName: String?, val collectionId: String?)
data class Collection(val id: String, val title: String, val description: String?, val count: Int, val cover: String?, val owner: Owner)
data class Entry(val id: String, val title: String, val note: String?, val photo: String?, val platformName: String?, val itemId: String?)
data class Invite(val code: String, val role: String, val createdAt: String, val usedBy: String?)
data class AdminMember(val id: String, val name: String, val email: String, val role: String, val banned: Boolean, val invitesLeft: Int, val uploads: Int, val used: Long, val canDownload: Boolean)
data class Request(val id: String, val name: String, val email: String, val message: String?, val createdAt: String, val games: Int)
data class Storage(val files: Int, val bytes: Long, val free: Long?, val total: Long?, val configured: Boolean, val maxFile: Long, val userQuota: Long)
data class AdminSettings(val requestsOpen: Boolean, val memberInvites: Int, val storage: Storage?)
data class Check(val open: Item?, val mine: Item?)
data class Uploaded(val item: Item, val duplicate: String?, val openId: String?, val otherVersions: List<Brief>)

private fun JSONObject.str(k: String): String? = if (!has(k) || isNull(k)) null else optString(k).takeIf { it.isNotBlank() && it != "null" }
private fun JSONObject.intOrNull(k: String): Int? = if (!has(k) || isNull(k)) null else optInt(k)
private fun <T> JSONArray?.objs(f: (JSONObject) -> T): List<T> = if (this == null) emptyList() else (0 until length()).map { f(getJSONObject(it)) }
private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

private fun owner(o: JSONObject?) = Owner(o?.optString("id") ?: "", o?.optString("name") ?: "", o?.optInt("avatarVersion") ?: 0)
private fun brief(o: JSONObject) = Brief(o.getString("id"), o.optString("title"), o.str("region"), o.str("version"))
private fun item(o: JSONObject) = Item(
    o.getString("id"), o.optString("title"), o.optString("platform"), o.optString("platformName"), o.str("region"), o.str("version"),
    o.str("filename"), o.optString("kind"), o.optString("status"), o.str("license"), o.str("licenseNote"), o.str("rejectReason"),
    o.str("description"), o.str("developer"), o.str("genre"), o.intOrNull("year"), o.optLong("size"), o.optString("sha256"),
    o.str("md5"), o.str("crc32"), o.str("ext"), o.optInt("downloads"), o.optInt("favorites"), owner(o.optJSONObject("owner")),
    o.optBoolean("mine"), o.str("createdAt"), o.optJSONArray("similar").objs(::brief),
)

class Api(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("svaga_id", Context.MODE_PRIVATE)
    val signedIn: Boolean get() = prefs.getString("refresh", null) != null
    val email: String? get() = prefs.getString("email", null)
    val name: String? get() = prefs.getString("name", null)
    val userId: String? get() = prefs.getString("uid", null)
    val token: String? get() = prefs.getString("access", null)

    private fun open(method: String, path: String): HttpURLConnection {
        val c = URL(BASE_URL + path).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 12_000
        c.readTimeout = 30_000
        c.setRequestProperty("accept", "application/json")
        prefs.getString("access", null)?.let { c.setRequestProperty("authorization", "Bearer $it") }
        return c
    }

    private fun read(c: HttpURLConnection): Pair<Int, JSONObject?> {
        val status = c.responseCode
        val text = (if (status < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        return status to runCatching { JSONObject(text) }.getOrNull()
    }

    private fun call(method: String, path: String, body: JSONObject? = null, auth: Boolean = true, retried: Boolean = false): JSONObject {
        val c = open(method, path)
        if (!auth) c.setRequestProperty("authorization", "")
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("content-type", "application/json")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
        }
        val (status, json) = read(c)
        if (status == 401 && auth && !retried && refresh()) return call(method, path, body, true, true)
        if (status >= 400) throw ApiError(status, json?.optString("error")?.takeIf { it.isNotBlank() } ?: "http_$status")
        return json ?: JSONObject()
    }

    /** Makes sure the access token is fresh before a long upload or download. */
    fun ensureFresh() { runCatching { call("GET", "/v1/vault/me") } }

    private fun refresh(): Boolean {
        val r = prefs.getString("refresh", null) ?: return false
        return try {
            keep(call("POST", "/v1/auth/refresh", JSONObject().put("refreshToken", r), auth = false))
            true
        } catch (e: ApiError) {
            if (e.status == 400 || e.status == 401 || e.status == 403) prefs.edit().clear().apply()
            false
        } catch (e: Exception) { false }
    }

    private fun keep(o: JSONObject) {
        val e = prefs.edit().putString("access", o.getString("accessToken")).putString("refresh", o.getString("refreshToken"))
        o.optJSONObject("user")?.let { u ->
            e.putString("uid", u.optString("id")).putString("email", u.optString("email"))
                .putString("name", u.optString("displayName").takeIf { it.isNotBlank() && it != "null" })
        }
        e.apply()
    }

    fun signIn(email: String, password: String) =
        keep(call("POST", "/v1/auth/login", JSONObject().put("email", email.trim()).put("password", password), auth = false))
    fun register(email: String, password: String, name: String) =
        keep(call("POST", "/v1/auth/register", JSONObject().put("email", email.trim()).put("password", password).put("displayName", name.trim()), auth = false))
    fun adopt(access: String, refresh: String, uid: String?, email: String?, name: String?) {
        prefs.edit().putString("access", access).putString("refresh", refresh).putString("uid", uid).putString("email", email)
            .putString("name", name?.takeIf { it.isNotBlank() && it != "null" }).apply()
    }
    fun signOut() {
        val r = prefs.getString("refresh", null)
        prefs.edit().clear().apply()
        if (r != null) runCatching { call("POST", "/v1/auth/logout", JSONObject().put("refreshToken", r), auth = false) }
    }

    // ------------------------------------------------------------ membership

    fun me(): MeVault {
        val o = call("GET", "/v1/vault/me")
        return MeVault(o.optBoolean("member"), o.str("role"), o.intOrNull("invitesLeft"), o.optBoolean("canModerate"), o.optBoolean("canManage"),
            o.optBoolean("requestsOpen"), o.optJSONObject("request")?.str("status"), o.optBoolean("canDownload"))
    }
    fun join(code: String) { call("POST", "/v1/vault/join", JSONObject().put("code", code.trim().uppercase())) }
    fun request(message: String) { call("POST", "/v1/vault/request", JSONObject().put("message", message)) }
    fun invites(): Pair<Int?, List<Invite>> {
        val o = call("GET", "/v1/vault/invites")
        return o.intOrNull("invitesLeft") to o.optJSONArray("items").objs {
            Invite(it.getString("code"), it.optString("role"), it.optString("createdAt"), it.optJSONObject("usedBy")?.optString("name"))
        }
    }
    fun newInvite(role: String?): String = call("POST", "/v1/vault/invites", JSONObject().apply { role?.let { put("role", it) } }).getString("code")
    fun deleteInvite(code: String) { call("DELETE", "/v1/vault/invites/${enc(code)}") }

    // ------------------------------------------------------------ catalogue

    fun home(): Home {
        val o = call("GET", "/v1/vault/home")
        val s = o.optJSONObject("stats") ?: JSONObject()
        return Home(o.optJSONArray("fresh").objs(::item), o.optJSONArray("popular").objs(::item), o.optJSONArray("recommended").objs(::item),
            o.optJSONArray("platforms").objs { PlatformCount(it.getString("key"), it.optString("name"), it.optInt("count")) },
            s.optInt("open"), s.optInt("members"), s.optInt("mine"), o.optInt("pending"))
    }
    fun platforms(): List<PlatformCount> = call("GET", "/v1/vault/platforms").optJSONArray("platforms").objs { PlatformCount(it.getString("key"), it.optString("name"), it.optInt("count")) }
    fun library(q: String, platform: String, region: String, sort: String, offset: Int, openOnly: Boolean): List<Item> =
        call("GET", "/v1/vault/library?q=${enc(q)}&platform=${enc(platform)}&region=${enc(region)}&sort=$sort&offset=$offset&scope=${if (openOnly) "open" else "all"}").optJSONArray("items").objs(::item)
    fun item(id: String): ItemPage {
        val o = call("GET", "/v1/vault/items/$id")
        return ItemPage(item(o.getJSONObject("item")), o.optBoolean("favorite"), o.optJSONArray("versions").objs(::brief), o.optBoolean("canModerate"),
            o.optBoolean("canDownload"), o.str("downloadBlocked"))
    }
    fun mine(): Mine {
        val o = call("GET", "/v1/vault/mine")
        return Mine(o.optJSONArray("uploads").objs(::item), o.optJSONArray("downloads").objs(::item), o.optJSONArray("favorites").objs(::item),
            o.optLong("used"), if (o.isNull("quota")) null else o.optLong("quota"), o.optLong("maxFile"))
    }
    fun favorite(id: String, on: Boolean) { call(if (on) "PUT" else "DELETE", "/v1/vault/items/$id/favorite") }
    fun edit(id: String, fields: JSONObject): Item = item(call("PUT", "/v1/vault/items/$id", fields).getJSONObject("item"))
    fun propose(id: String, license: String, note: String) {
        call("POST", "/v1/vault/items/$id/propose", JSONObject().put("license", license).put("note", note).put("confirm", true))
    }
    fun withdraw(id: String) { call("POST", "/v1/vault/items/$id/withdraw") }
    fun delete(id: String) { call("DELETE", "/v1/vault/items/$id") }
    fun check(sha256: String): Check {
        val o = call("GET", "/v1/vault/check?sha256=$sha256")
        return Check(o.optJSONObject("open")?.let(::item), o.optJSONObject("mine")?.let(::item))
    }

    /**
     * Uploads a file straight to the Svaga Yandex Disk: the server hands out a one-time link, the phone sends the bytes there,
     * then the server checks size and hashes. Returns null-free result; [Uploaded.duplicate] == "mine" when nothing had to be sent.
     */
    fun upload(name: String, size: Long, sha256: String, md5: String, crc32: String, head: ByteArray, input: () -> InputStream, progress: (Float) -> Unit): Uploaded {
        val start = call("POST", "/v1/vault/upload/start", JSONObject().put("name", name).put("size", size).put("sha256", sha256).put("md5", md5)
            .put("crc32", crc32).put("head", android.util.Base64.encodeToString(head, android.util.Base64.NO_WRAP)))
        if (start.optBoolean("done")) return Uploaded(item(start.getJSONObject("item")), "mine", null, emptyList())
        val c = URL(start.getString("href")).openConnection() as HttpURLConnection
        c.requestMethod = start.optString("method", "PUT")
        c.doOutput = true
        c.connectTimeout = 20_000
        c.readTimeout = 300_000
        c.setRequestProperty("content-type", "application/octet-stream")
        c.setFixedLengthStreamingMode(size)
        input().use { inp ->
            c.outputStream.use { out ->
                val buf = ByteArray(64 * 1024)
                var done = 0L
                while (true) {
                    val n = inp.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    done += n
                    progress((done.toFloat() / size).coerceAtMost(1f))
                }
            }
        }
        if (c.responseCode >= 300) throw ApiError(c.responseCode, "disk_upload_failed")
        val o = call("POST", "/v1/vault/upload/${start.getString("uploadId")}/finish")
        return Uploaded(item(o.getJSONObject("item")), o.str("duplicate"), o.str("openId"), o.optJSONArray("otherVersions").objs(::brief))
    }

    /** Downloads an item's file and checks its SHA-256. */
    fun download(it: Item, dest: File, progress: (Float) -> Unit) {
        val link = call("GET", "/v1/vault/items/${it.id}/link").getString("url")
        // the link points to Yandex Disk; it may redirect to a download server
        var c = URL(link).openConnection() as HttpURLConnection
        c.connectTimeout = 20_000
        c.readTimeout = 120_000
        var hops = 0
        while (c.responseCode in 300..399 && hops++ < 5) {
            val next = c.getHeaderField("Location") ?: break
            c = URL(next).openConnection() as HttpURLConnection
            c.readTimeout = 120_000
        }
        if (c.responseCode >= 400) throw ApiError(c.responseCode, "disk_download_failed")
        val total = c.contentLengthLong.takeIf { it > 0 } ?: it.size
        val md = MessageDigest.getInstance("SHA-256")
        val tmp = File(dest.parentFile, dest.name + ".part")
        c.inputStream.use { inp ->
            tmp.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                var done = 0L
                while (true) {
                    val n = inp.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    md.update(buf, 0, n)
                    done += n
                    progress((done.toFloat() / total).coerceAtMost(1f))
                }
            }
        }
        val got = md.digest().joinToString("") { b -> "%02x".format(b) }
        if (got != it.sha256) { tmp.delete(); throw ApiError(0, "hash_mismatch") }
        if (dest.exists()) dest.delete()
        tmp.renameTo(dest)
    }

    fun find(q: String): List<Item> = call("GET", "/v1/vault/find?q=${enc(q)}").optJSONArray("items").objs(::item)

    // ------------------------------------------------------------ community

    fun members(): List<Member> = call("GET", "/v1/vault/members").optJSONArray("items").objs {
        Member(it.getString("id"), it.optString("name"), it.optInt("avatarVersion"), it.optString("role"), it.optInt("shared"), it.optInt("uploads"), it.str("joinedAt"))
    }
    fun activity(): List<Activity> = call("GET", "/v1/vault/activity").optJSONArray("items").objs {
        Activity(it.optString("kind"), it.optString("at"), owner(it.optJSONObject("user")), it.str("itemId"), it.str("title"), it.str("platformName"), it.str("collectionId"))
    }
    private fun collection(o: JSONObject) = Collection(o.getString("id"), o.optString("title"), o.str("description"), o.optInt("count"), o.str("cover"), owner(o.optJSONObject("owner")))
    fun collections(): List<Collection> = call("GET", "/v1/vault/collections").optJSONArray("items").objs(::collection)
    fun collection(id: String): Triple<Collection, Boolean, List<Entry>> {
        val o = call("GET", "/v1/vault/collections/$id")
        return Triple(collection(o.getJSONObject("collection")), o.optBoolean("mine"), o.optJSONArray("entries").objs {
            Entry(it.getString("id"), it.optString("title"), it.str("note"), it.str("photo"), it.str("platformName"), it.str("itemId"))
        })
    }
    fun newCollection(title: String, description: String): String =
        call("POST", "/v1/vault/collections", JSONObject().put("title", title).put("description", description)).getString("id")
    fun deleteCollection(id: String) { call("DELETE", "/v1/vault/collections/$id") }
    fun addEntry(cid: String, title: String, note: String, photo: String?, platform: String?, itemId: String?) {
        val b = JSONObject().put("title", title).put("note", note)
        photo?.let { b.put("photo", it) }; platform?.let { b.put("platform", it) }; itemId?.let { b.put("itemId", it) }
        call("POST", "/v1/vault/collections/$cid/entries", b)
    }
    fun deleteEntry(cid: String, eid: String) { call("DELETE", "/v1/vault/collections/$cid/entries/$eid") }
    fun uploadPhoto(jpeg: ByteArray): String {
        ensureFresh()
        val c = open("POST", "/v1/vault/photos")
        c.doOutput = true
        c.setRequestProperty("content-type", "image/jpeg")
        c.outputStream.use { it.write(jpeg) }
        val (status, json) = read(c)
        if (status >= 400) throw ApiError(status, json?.optString("error") ?: "http_$status")
        return json!!.getString("id")
    }

    // ------------------------------------------------------------ admin

    fun queue(): List<Item> = call("GET", "/v1/vault/admin/queue").optJSONArray("items").objs { o -> item(o) }
    fun approve(id: String) { call("POST", "/v1/vault/admin/items/$id/approve") }
    fun reject(id: String, reason: String) { call("POST", "/v1/vault/admin/items/$id/reject", JSONObject().put("reason", reason)) }
    fun unpublish(id: String, reason: String) { call("POST", "/v1/vault/admin/items/$id/unpublish", JSONObject().put("reason", reason)) }
    fun adminMembers(): List<AdminMember> = call("GET", "/v1/vault/admin/members").optJSONArray("items").objs {
        AdminMember(it.getString("id"), it.optString("name"), it.optString("email"), it.optString("role"), it.optBoolean("banned"), it.optInt("invitesLeft"), it.optInt("uploads"), it.optLong("used"), it.optBoolean("canDownload"))
    }
    fun setMember(id: String, fields: JSONObject) { call("PUT", "/v1/vault/admin/members/$id", fields) }
    fun allowDownload(id: String, allowed: Boolean) { call("PUT", "/v1/vault/admin/members/$id/download", JSONObject().put("allowed", allowed)) }
    fun requests(): List<Request> = call("GET", "/v1/vault/admin/requests").optJSONArray("items").objs {
        Request(it.getString("id"), it.optString("name"), it.optString("email"), it.str("message"), it.optString("createdAt"), it.optInt("games"))
    }
    fun decide(id: String, approve: Boolean) { call("POST", "/v1/vault/admin/requests/$id/${if (approve) "approve" else "reject"}") }
    fun adminSettings(): AdminSettings {
        val o = call("GET", "/v1/vault/admin/settings")
        val s = o.optJSONObject("storage")
        return AdminSettings(o.optBoolean("requestsOpen"), o.optInt("memberInvites", 3),
            s?.let { Storage(it.optInt("files"), it.optLong("bytes"), if (it.isNull("free")) null else it.optLong("free"), if (it.isNull("total")) null else it.optLong("total"),
                it.optBoolean("configured"), it.optLong("maxFile"), it.optLong("userQuota")) })
    }
    fun saveSettings(requestsOpen: Boolean?, memberInvites: Int?) {
        val b = JSONObject()
        requestsOpen?.let { b.put("requestsOpen", it) }
        memberInvites?.let { b.put("memberInvites", it) }
        call("PUT", "/v1/vault/admin/settings", b)
    }
}
