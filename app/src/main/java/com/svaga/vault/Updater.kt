package com.svaga.vault

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * The GitHub build, so it updates itself from there:
 * reads the latest release, compares the build number hidden in its notes (<!-- vc:N -->),
 * downloads the APK and hands it to the Android installer.
 */
object Updater {
    private val LATEST = "https://api.github.com/repos/${Config.REPO}/releases/latest"

    /** [build] stays hidden: every build is named 1.0, the number only tells which one is newer. */
    data class Offer(val version: String, val build: Int, val notes: String, val url: String)

    var offer by mutableStateOf<Offer?>(null)
        private set
    var progress by mutableStateOf<Float?>(null)
        private set
    var checking by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
    var upToDate by mutableStateOf(false)
        private set
    private var file: File? = null

    /** Only the GitHub build updates itself; store builds are updated by their store. */
    val selfUpdating: Boolean get() = BuildConfig.STORE == "github"

    suspend fun check(ctx: Context, manual: Boolean = false) {
        if (!selfUpdating) return
        val prefs = ctx.getSharedPreferences("svaga_updates", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (!manual && now - prefs.getLong("last", 0) < 6 * 3600_000L) return
        checking = true
        failed = false
        try {
            val o = withContext(Dispatchers.IO) {
                val c = URL(LATEST).openConnection() as HttpURLConnection
                c.connectTimeout = 15_000
                c.readTimeout = 20_000
                c.setRequestProperty("accept", "application/vnd.github+json")
                if (c.responseCode != 200) throw java.io.IOException("http ${c.responseCode}")
                JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            }
            prefs.edit().putLong("last", now).apply()
            val body = o.optString("body")
            val build = Regex("<!--\\s*vc:(\\d+)\\s*-->").find(body)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            val assets = o.optJSONArray("assets")
            var url: String? = null
            if (assets != null) for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (a.optString("name") == Config.APK) url = a.optString("browser_download_url")
            }
            if (url != null && build > BuildConfig.VERSION_CODE) {
                offer = Offer(o.optString("tag_name").removePrefix("v").ifBlank { BuildConfig.VERSION_NAME }, build, body.replace(Regex("<!--.*?-->"), "").trim(), url)
                upToDate = false
            } else {
                offer = null
                upToDate = true
            }
        } catch (e: Exception) {
            if (manual) failed = true
        } finally {
            checking = false
        }
    }

    suspend fun download(activity: Activity) {
        val o = offer ?: return
        progress = 0f
        failed = false
        try {
            val out = withContext(Dispatchers.IO) {
                val dir = File(activity.cacheDir, "updates").apply { mkdirs() }
                dir.listFiles()?.forEach { it.delete() }
                val f = File(dir, "update-${o.build}.apk")
                var c = URL(o.url).openConnection() as HttpURLConnection
                // GitHub sends the file from another host; follow the redirects by hand (HTTPS to HTTPS is fine, but be explicit)
                var hops = 0
                while (c.responseCode in 300..399 && hops++ < 5) {
                    val next = c.getHeaderField("Location") ?: break
                    c = URL(next).openConnection() as HttpURLConnection
                }
                if (c.responseCode != 200) throw java.io.IOException("http ${c.responseCode}")
                val total = c.contentLengthLong.takeIf { it > 0 } ?: 15_000_000L
                c.inputStream.use { input ->
                    f.outputStream().use { output ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        var last = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n)
                            done += n
                            if (done - last > 256 * 1024) {
                                last = done
                                val p = (done.toFloat() / total).coerceIn(0f, 1f)
                                withContext(Dispatchers.Main) { progress = p }
                            }
                        }
                    }
                }
                f
            }
            file = out
            progress = 1f
            install(activity)
        } catch (e: Exception) {
            progress = null
            failed = true
        }
    }

    fun install(activity: Activity) {
        val f = file ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !activity.packageManager.canRequestPackageInstalls()) {
            // the first time Android asks to allow installs from this app; after that the button works again
            activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}")))
            return
        }
        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.files", f)
        try {
            activity.startActivity(
                Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        } catch (e: Exception) {
            failed = true
        }
    }

    val ready: Boolean get() = file?.exists() == true && progress == 1f
}

@androidx.compose.runtime.Composable
fun UpdateBanner() {
    val o = Updater.offer ?: return
    val act = androidx.compose.ui.platform.LocalContext.current as? Activity ?: return
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var hidden by androidx.compose.runtime.remember { mutableStateOf(false) }
    if (hidden) return
    androidx.compose.foundation.layout.Row(
        androidx.compose.ui.Modifier.fillMaxWidthCompat(),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.weight(1f)) {
            Body(tr("Вышло обновление", "Update available"), weight = androidx.compose.ui.text.font.FontWeight.SemiBold, size = 14.sp)
            Caption(Updater.progress?.let { if (it < 1f) tr("Скачиваю… ${(it * 100).toInt()}%", "Downloading… ${(it * 100).toInt()}%") else tr("Готово к установке", "Ready to install") }
                ?: tr("Версия ${o.version}", "Version ${o.version}"))
        }
        SvButton(if (Updater.ready) tr("Установить", "Install") else tr("Обновить", "Update"), {
            if (Updater.ready) Updater.install(act) else scope.launch { Updater.download(act) }
        }, enabled = Updater.progress == null || Updater.ready)
        IconBtn(androidx.compose.material.icons.Icons.Filled.Close, { hidden = true }, tint = Muted)
    }
}

private fun androidx.compose.ui.Modifier.fillMaxWidthCompat() = this.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
    .clip(RoundedCornerShape(14.dp)).background(Panel2).padding(horizontal = 14.dp, vertical = 8.dp)
