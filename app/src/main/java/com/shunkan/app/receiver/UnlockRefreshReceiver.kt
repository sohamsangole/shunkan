package com.shunkan.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.shunkan.app.data.RefreshResult
import com.shunkan.app.data.ShunkanRepository
import com.shunkan.app.widget.ShunkanWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class UnlockRefreshReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action !in SUPPORTED_ACTIONS) return

        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                handleRefresh(
                    action = action,
                    repository = ShunkanRepository.from(context),
                    onUpdated = { widgetUpdater(context) }
                )
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        val SUPPORTED_ACTIONS = setOf(
            Intent.ACTION_SCREEN_OFF,
            Intent.ACTION_SCREEN_ON,
            Intent.ACTION_USER_PRESENT
        )

        @Volatile
        var widgetUpdater: suspend (Context) -> Unit = { ctx -> ShunkanWidget.updateAll(ctx) }

        internal suspend fun handleRefresh(
            action: String?,
            repository: ShunkanRepository,
            onUpdated: suspend () -> Unit = {}
        ): RefreshResult? {
            if (action !in SUPPORTED_ACTIONS) return null

            val result = when (action) {
                Intent.ACTION_SCREEN_OFF -> repository.prepareNextKanji()
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT ->
                    repository.consumeWakeOrRefreshIfDue()
                else -> null
            }

            if (result is RefreshResult.Updated) {
                onUpdated()
            }
            return result
        }
    }
}
