package com.geminidesktop.android.domain.util

/**
 * Minimal cross-platform reentrant/mutual-exclusion lock for synchronous thread-safe state.
 */
expect class PlatformLock() {
    inline fun <T> withLock(block: () -> T): T
}

/**
 * Lightweight cross-platform thread-safe mutable map replacing `java.util.concurrent.ConcurrentHashMap`.
 */
class ConcurrentMap<K, V> {
    private val lock = PlatformLock()
    private val delegate = LinkedHashMap<K, V>()

    operator fun get(key: K): V? = lock.withLock { delegate[key] }

    operator fun set(key: K, value: V): V? = lock.withLock { delegate.put(key, value) }

    fun put(key: K, value: V): V? = lock.withLock { delegate.put(key, value) }

    fun putIfAbsent(key: K, value: V): V? = lock.withLock {
        val existing = delegate[key]
        if (existing == null) {
            delegate[key] = value
        }
        existing
    }

    fun remove(key: K): V? = lock.withLock { delegate.remove(key) }

    fun remove(key: K, value: V): Boolean = lock.withLock {
        if (delegate[key] == value) {
            delegate.remove(key)
            true
        } else {
            false
        }
    }

    fun clear() = lock.withLock { delegate.clear() }

    fun isEmpty(): Boolean = lock.withLock { delegate.isEmpty() }

    fun keysSnapshot(): Set<K> = lock.withLock { delegate.keys.toSet() }

    fun valuesSnapshot(): List<V> = lock.withLock { delegate.values.toList() }

    fun entriesSnapshot(): List<Pair<K, V>> = lock.withLock { delegate.entries.map { it.key to it.value } }

    fun getOrPut(key: K, defaultValue: () -> V): V = lock.withLock {
        delegate.getOrPut(key, defaultValue)
    }

    fun compute(key: K, remapping: (K, V?) -> V?): V? = lock.withLock {
        val updated = remapping(key, delegate[key])
        if (updated == null) {
            delegate.remove(key)
        } else {
            delegate[key] = updated
        }
        updated
    }
}
