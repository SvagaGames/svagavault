package com.svaga.vault

import java.util.Locale

/** Russian on Russian-speaking phones (and other CIS languages), English elsewhere. */
val RU: Boolean = Locale.getDefault().language in setOf("ru", "uk", "be", "kk", "ky", "uz", "tg", "hy", "az", "ka")

fun tr(ru: String, en: String) = if (RU) ru else en

/** "1 фильм / 2 фильма / 5 фильмов" */
fun plural(n: Int, one: String, few: String, many: String): String {
    val a = n % 100
    val b = n % 10
    return when {
        a in 11..14 -> many
        b == 1 -> one
        b in 2..4 -> few
        else -> many
    }
}

fun dateRu(iso: String?): String {
    if (iso.isNullOrBlank()) return ""
    return runCatching {
        val d = java.time.LocalDate.parse(iso.take(10))
        val m = if (RU) listOf("января", "февраля", "марта", "апреля", "мая", "июня", "июля", "августа", "сентября", "октября", "ноября", "декабря")
        else listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        if (RU) "${d.dayOfMonth} ${m[d.monthValue - 1]} ${d.year}" else "${m[d.monthValue - 1]} ${d.dayOfMonth}, ${d.year}"
    }.getOrDefault(iso.take(10))
}

fun ago(iso: String?): String {
    if (iso.isNullOrBlank()) return ""
    return runCatching {
        val t = java.time.Instant.parse(iso)
        val min = java.time.Duration.between(t, java.time.Instant.now()).toMinutes()
        when {
            min < 1 -> tr("только что", "just now")
            min < 60 -> tr("$min мин назад", "$min min ago")
            min < 24 * 60 -> tr("${min / 60} ч назад", "${min / 60} h ago")
            min < 48 * 60 -> tr("вчера", "yesterday")
            else -> dateRu(iso)
        }
    }.getOrDefault("")
}
