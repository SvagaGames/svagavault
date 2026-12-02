package com.svaga.vault

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.ui.graphics.vector.ImageVector

object Config {
    const val APP = "Svaga Vault"
    const val LOGO = "VAULT"
    const val REPO = "SvagaGames/svagavault"
    const val APK = "SvagaVault.apk"
    const val SITE = "https://svagagames.github.io/svaga-archive/vault/"
    const val PRIVACY = "https://svagagames.github.io/svaga-archive/vault/privacy.html"
    val playingIcon: ImageVector get() = Icons.Filled.Inventory2
    fun statusName(key: String): String = when (key) {
        "personal" -> tr("Личное", "Personal")
        "open" -> tr("Открытая библиотека", "Open library")
        "pending" -> tr("На проверке", "Under review")
        else -> key
    }
}

fun roleName(r: String?) = when (r) {
    "creator" -> tr("Создатель", "Creator")
    "admin" -> tr("Администратор", "Administrator")
    "moderator" -> tr("Модератор", "Moderator")
    "member" -> tr("Участник", "Member")
    "newbie" -> tr("Новый участник", "Newcomer")
    else -> ""
}

fun licenseName(l: String?) = when (l) {
    "homebrew" -> tr("Homebrew (свободная разработка)", "Homebrew")
    "public_domain" -> tr("Общественное достояние", "Public domain")
    "open_license" -> tr("Открытая лицензия", "Open licence")
    "permission" -> tr("С разрешения правообладателя", "With the rights holder's permission")
    else -> tr("Личный файл", "Personal file")
}

fun sizeText(b: Long): String = when {
    b >= 1024L * 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f ГБ", b / 1024.0 / 1024 / 1024).let { if (RU) it else it.replace("ГБ", "GB") }
    b >= 1024L * 1024 -> String.format(java.util.Locale.US, "%.1f МБ", b / 1024.0 / 1024).let { if (RU) it else it.replace("МБ", "MB") }
    else -> "${(b / 1024).coerceAtLeast(1)} " + tr("КБ", "KB")
}
