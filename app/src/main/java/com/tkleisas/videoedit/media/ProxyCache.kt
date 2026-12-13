package com.tkleisas.videoedit.media

import java.io.File

/** One cached proxy file; [modifiedAt] is epoch milliseconds from [File]. */
data class ProxyCacheEntry(
    val path: String,
    val sizeBytes: Long,
    val modifiedAt: Long,
)

/**
 * LRU-by-mtime eviction for generated editing proxies. Missing/deleted proxies
 * are harmless: preview falls back to the original URI and export always reads
 * originals.
 */
object ProxyCache {

    const val DEFAULT_MAX_BYTES = 512L * 1024L * 1024L

    /** Entries to delete, oldest first, until the remaining size fits [maxBytes]. */
    fun evictionPlan(
        entries: List<ProxyCacheEntry>,
        maxBytes: Long = DEFAULT_MAX_BYTES,
    ): List<ProxyCacheEntry> {
        if (maxBytes < 0L) return entries.sortedBy { it.modifiedAt }
        var total = entries.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        if (total <= maxBytes) return emptyList()
        val doomed = mutableListOf<ProxyCacheEntry>()
        for (entry in entries.sortedBy { it.modifiedAt }) {
            if (total <= maxBytes) break
            doomed += entry
            total -= entry.sizeBytes.coerceAtLeast(0L)
        }
        return doomed
    }

    /** Delete LRU entries under [directory] until the cache fits [maxBytes]. */
    fun evict(directory: File, maxBytes: Long = DEFAULT_MAX_BYTES) {
        val files = directory.listFiles()?.filter { it.isFile } ?: return
        val entries = files.map {
            ProxyCacheEntry(it.absolutePath, it.length(), it.lastModified())
        }
        evictionPlan(entries, maxBytes).forEach { entry ->
            runCatching { File(entry.path).delete() }
        }
    }
}
