package com.vexa.vpn

import java.util.Locale

fun formatDuration(totalSec: Long): String {
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return String.format(Locale.ROOT, "%02d:%02d:%02d", h, m, s)
}

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes Б"
    val units = listOf("КБ", "МБ", "ГБ", "ТБ")
    var v = bytes.toDouble()
    var i = -1
    while (v >= 1024 && i < units.lastIndex) {
        v /= 1024
        i++
    }
    val digits = if (v >= 100) 0 else if (v >= 10) 1 else 2
    return String.format(Locale.getDefault(), "%.${digits}f %s", v, units[i])
}

fun formatSpeed(bytesPerSec: Long): String = formatBytes(bytesPerSec) + "/с"
