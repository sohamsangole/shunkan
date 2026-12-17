package com.shunkan.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.InputStream

class StrokeRepository(
    private val openAssetStream: () -> InputStream
) {
    constructor(context: Context) : this(
        openAssetStream = { context.applicationContext.assets.open(ASSET_FILE_NAME) }
    )

    private val loadMutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var cache: Map<String, List<String>>? = null

    suspend fun ensureLoaded(): Map<String, List<String>> {
        cache?.let { return it }
        return loadMutex.withLock {
            cache?.let { return@withLock it }
            val parsed = withContext(Dispatchers.IO) {
                val raw = openAssetStream().bufferedReader(Charsets.UTF_8).use { it.readText() }
                json.decodeFromString<Map<String, List<String>>>(raw)
            }
            cache = parsed
            parsed
        }
    }

    suspend fun strokesFor(character: String): List<String> =
        ensureLoaded()[character].orEmpty()

    fun cachedStrokesFor(character: String): List<String> =
        cache?.get(character).orEmpty()

    companion object {
        const val ASSET_FILE_NAME = "kanji_strokes.json"
    }
}
