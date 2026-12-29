package net.hyprcore.gtksync

import java.text.DateFormat
import java.util.Date
import java.util.Locale

data class RemoteFile(
    val path: String,
    val ts: Long,
    val size: Long,
)

fun formatSize(size: Long): String {
    if (size < 1024) return "$size B"
    val kb = size / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.1f GB", mb / 1024.0)
}

fun formatWhen(ts: Long): String {
    if (ts <= 0L) return ""
    return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
        .format(Date(ts * 1000L))
}
