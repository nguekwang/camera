package dev.nguekwang.vnitas.playback

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import java.util.TreeSet

/**
 * Least-recently-used evictor whose size limit can change while the app
 * runs (the media cache size in temperatio).
 */
@UnstableApi
class AdjustableLruEvictor(@Volatile private var maxBytes: Long) : CacheEvictor {
    private val spans = TreeSet<CacheSpan> { a, b ->
        val t = a.lastTouchTimestamp.compareTo(b.lastTouchTimestamp)
        if (t != 0) t else a.compareTo(b)
    }
    private var currentSize = 0L
    @Volatile private var cache: Cache? = null

    val sizeBytes: Long get() = synchronized(this) { currentSize }

    /** Changes the limit and trims right away when it got smaller. */
    fun setMaxBytes(bytes: Long) {
        maxBytes = bytes
        val c = cache ?: return
        synchronized(c) { evict(c, 0) }
    }

    override fun requiresCacheSpanTouches(): Boolean = true

    override fun onCacheInitialized() {}

    override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
        this.cache = cache
        if (length != C_LENGTH_UNSET) evict(cache, length)
    }

    override fun onSpanAdded(cache: Cache, span: CacheSpan) {
        this.cache = cache
        synchronized(this) {
            spans.add(span)
            currentSize += span.length
        }
        evict(cache, 0)
    }

    override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
        synchronized(this) {
            if (spans.remove(span)) currentSize -= span.length
        }
    }

    override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
        onSpanRemoved(cache, oldSpan)
        onSpanAdded(cache, newSpan)
    }

    private fun evict(cache: Cache, requiredSpace: Long) {
        while (true) {
            val victim = synchronized(this) {
                if (currentSize + requiredSpace <= maxBytes || spans.isEmpty()) null else spans.first()
            } ?: return
            try {
                cache.removeSpan(victim)
            } catch (e: Exception) {
                synchronized(this) { if (spans.remove(victim)) currentSize -= victim.length }
            }
        }
    }

    private companion object {
        const val C_LENGTH_UNSET = -1L
    }
}
