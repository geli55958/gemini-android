package com.geminidesktop.android.data.update

import com.geminidesktop.android.data.storage.AppJson
import com.geminidesktop.android.data.storage.AtomicFileStore
import com.geminidesktop.android.data.storage.readJsonOrNull
import com.geminidesktop.android.data.storage.writeJsonAtomic
import com.geminidesktop.android.domain.update.UpdateCacheState
import com.geminidesktop.android.domain.update.UpdateStateStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Atomic JSON-file persistence for ETag, cached GitHub release summary,
 * last-check timestamp, and ignored tag.
 */
class FileUpdateStateStore(
    private val stateFile: File
) : UpdateStateStore {

    private val mutex = Mutex()

    override suspend fun read(): UpdateCacheState = mutex.withLock {
        withContext(Dispatchers.IO) {
            AtomicFileStore.readJsonOrNull<UpdateCacheState>(stateFile, AppJson)
                ?: UpdateCacheState()
        }
    }

    override suspend fun write(state: UpdateCacheState) = mutex.withLock {
        withContext(Dispatchers.IO) {
            AtomicFileStore.writeJsonAtomic(stateFile, state, AppJson)
        }
    }
}
