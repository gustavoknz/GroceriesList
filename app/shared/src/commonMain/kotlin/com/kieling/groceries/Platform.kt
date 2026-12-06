package com.kieling.groceries

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform

expect fun getCurrentTimestamp(): Long

fun formatDate(epochMillis: Long): String {
    val instant = Instant.fromEpochMilliseconds(epochMillis)
    val localDateTime = instant.toLocalDateTime(TimeZone.currentSystemDefault())
    val day = localDateTime.day
    val month = localDateTime.month.ordinal + 1
    val year = localDateTime.year % 100
    val hour = localDateTime.hour.toString().padStart(2, '0')
    val minute = localDateTime.minute.toString().padStart(2, '0')
    return "$day/$month/$year $hour:$minute"
}

fun String.stripAccents(): String {
    val builder = StringBuilder(length)
    for (char in this) {
        val replacement =
            when (char) {
                'á', 'à', 'ã', 'â', 'ä', 'å' -> 'a'
                'Á', 'À', 'Ã', 'Â', 'Ä', 'Å' -> 'A'
                'é', 'è', 'ê', 'ë' -> 'e'
                'É', 'È', 'Ê', 'Ë' -> 'E'
                'í', 'ì', 'î', 'ï' -> 'i'
                'Í', 'Ì', 'Î', 'Ï' -> 'I'
                'ó', 'ò', 'õ', 'ô', 'ö' -> 'o'
                'Ó', 'Ò', 'Õ', 'Ô', 'Ö' -> 'O'
                'ú', 'ù', 'û', 'ü' -> 'u'
                'Ú', 'Ù', 'Û', 'Ü' -> 'U'
                'ç' -> 'c'
                'Ç' -> 'C'
                'ñ' -> 'n'
                'Ñ' -> 'N'
                'ý', 'ÿ' -> 'y'
                'Ý' -> 'Y'
                else -> char
            }
        builder.append(replacement)
    }
    return builder.toString()
}
