package com.shunkan.app

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import com.shunkan.app.data.KanjiSeeder
import com.shunkan.app.data.RefreshResult
import com.shunkan.app.data.ShunkanRepository
import com.shunkan.app.data.StrokeRepository
import com.shunkan.app.data.UserPrefs
import com.shunkan.app.data.mindmap.MindmapRepository
import com.shunkan.app.data.local.KanjiDatabase
import com.shunkan.app.receiver.UnlockRefreshReceiver
import com.shunkan.app.widget.ShunkanWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ShunkanApplication : Application() {

    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: KanjiDatabase by lazy { KanjiDatabase.getInstance(this) }
    val userPrefs: UserPrefs by lazy { UserPrefs(this) }
    val kanjiSeeder: KanjiSeeder by lazy {
        KanjiSeeder(
            context = this,
            dao = database.kanjiDao(),
            userPrefs = userPrefs
        )
    }
    val strokeRepository: StrokeRepository by lazy { StrokeRepository(this) }
    val mindmapRepository: MindmapRepository by lazy { MindmapRepository(this) }
    val repository: ShunkanRepository by lazy {
        ShunkanRepository(
            dao = database.kanjiDao(),
            userPrefs = userPrefs,
            seeder = kanjiSeeder
        )
    }

    private val screenLifecycleReceiver = UnlockRefreshReceiver()

    override fun onCreate() {
        super.onCreate()

        // Dynamically register SCREEN_OFF / SCREEN_ON / USER_PRESENT so SCREEN_OFF prepares the next
        // kanji in the background while the screen is off.
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        registerReceiver(screenLifecycleReceiver, filter, Context.RECEIVER_EXPORTED)

        // Never block the first frame: seed Room, preload KanjiVG stroke paths, and prepare initial card.
        applicationScope.launch {
            runCatching { strokeRepository.ensureLoaded() }
            runCatching { repository.ensureCurrentKanji() }
        }
    }

    fun onAppBackgrounded() {
        applicationScope.launch {
            runCatching {
                if (!userPrefs.hasCompletedOnboarding()) return@launch
                val result = repository.prepareNextKanji(markPreparedForWake = false)
                if (result is RefreshResult.Updated) {
                    ShunkanWidget.updateAll(this@ShunkanApplication)
                }
            }
        }
    }
}
