package com.example.ui.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

fun formatDuration(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSec = ms / 1000L
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return if (mins >= 60L) {
        val hrs = mins / 60L
        val remMins = mins % 60L
        String.format(Locale.US, "%d:%02d:%02d", hrs, remMins, secs)
    } else {
        String.format(Locale.US, "%d:%02d", mins, secs)
    }
}

fun formatTimecode(ms: Long): String {
    val safe = ms.coerceAtLeast(0L)
    val mins = (safe / 60000L) % 60L
    val secs = (safe / 1000L) % 60L
    val tenths = (safe % 1000L) / 100L
    return String.format(Locale.US, "%02d:%02d.%d", mins, secs, tenths)
}

fun formatFileSize(bytes: Long): String = when {
    bytes <= 0L -> "—"
    bytes >= 1_073_741_824L -> String.format(Locale.US, "%.2f GB", bytes / 1_073_741_824.0)
    bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
    bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}

fun formatBitrate(bps: Long): String = when {
    bps <= 0L -> "—"
    bps >= 1_000_000L -> String.format(Locale.US, "%.1f Mbps", bps / 1_000_000.0)
    else -> String.format(Locale.US, "%.0f kbps", bps / 1000.0)
}

fun formatSignedEv(ev: Float): String {
    val sign = if (ev >= 0f) "+" else "-"
    return String.format(Locale.US, "%s%.2f EV", sign, abs(ev))
}

fun formatSignedPct(value: Float): String {
    val pct = (value * 100f).toInt()
    return if (pct >= 0) "+$pct%" else "$pct%"
}

fun formatTimestamp(ms: Long): String {
    val formatter = SimpleDateFormat("MMM d · HH:mm", Locale.US)
    return formatter.format(Date(ms))
}
