package com.shunkan.app.surfaces

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.service.wallpaper.WallpaperService
import androidx.test.core.app.ApplicationProvider
import com.shunkan.app.data.local.entities.KanjiEntity
import com.shunkan.app.receiver.UnlockRefreshReceiver
import com.shunkan.app.wallpaper.KanjiWallpaperRenderer
import com.shunkan.app.wallpaper.ShunkanWallpaperService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DisplaySurfacesTest {

    @Test
    fun wallpaperRendererDrawsVerticalPairSingleAndPlaceholderWithoutErrors() {
        val renderer = KanjiWallpaperRenderer()
        val bitmap = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Placeholder before DB finishes seeding
        renderer.draw(canvas, null)

        val difficult = KanjiEntity(
            id = "k_042",
            character = "食",
            meanings = listOf("to eat", "food", "meal"),
            onyomi = listOf("しょく"),
            kunyomi = listOf("た", "く"),
            jlpt = "n5",
            frequencyRank = 42,
            commonness = "very_common",
            strokeCount = 9,
            grade = null,
            tags = listOf("food")
        )
        val easy = KanjiEntity(
            id = "k_001",
            character = "日",
            meanings = listOf("day", "sun"),
            onyomi = listOf("にち"),
            kunyomi = listOf("ひ"),
            jlpt = "n5",
            frequencyRank = 1,
            commonness = "very_common",
            strokeCount = 4,
            grade = 1,
            tags = emptyList()
        )
        val sampleStrokes = listOf(
            "M52.75,10.5c0.11,0.98-0.16,2.64-0.97,3.93C44.5,25.88,31.12,41.62,14,52.25",
            "M52.75,15.5c5.88,4.62,22.88,18.25,33.75,25.5c3.05,2.03,6.75,3.75,9.75,4.62"
        )

        // Vertical pair: Difficult on top, Easy on bottom (clean static white kanji)
        renderer.drawPair(
            canvas = canvas,
            difficult = difficult,
            easy = easy
        )

        // Single fallback
        renderer.draw(canvas, difficult)

        // Zero-sized canvas guard
        val emptyBitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        renderer.drawPair(Canvas(emptyBitmap), difficult = difficult, easy = easy)

        bitmap.recycle()
        emptyBitmap.recycle()
    }

    @Test
    fun manifestRegistersWallpaperAndUnlockReceiverWithoutWidget() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager

        val wallpaperIntent = Intent(WallpaperService.SERVICE_INTERFACE).setPackage(context.packageName)
        val wallpaperServices = pm.queryIntentServices(wallpaperIntent, PackageManager.GET_META_DATA)
        val wallpaperService = wallpaperServices.firstOrNull {
            it.serviceInfo.name == ShunkanWallpaperService::class.java.name
        }
        assertNotNull("ShunkanWallpaperService must be registered in manifest", wallpaperService)
        assertEquals(
            android.Manifest.permission.BIND_WALLPAPER,
            wallpaperService!!.serviceInfo.permission
        )

        val unlockIntent = Intent(Intent.ACTION_USER_PRESENT).setPackage(context.packageName)
        val unlockReceivers = pm.queryBroadcastReceivers(unlockIntent, 0)
        assertTrue(
            "UnlockRefreshReceiver must be registered for USER_PRESENT",
            unlockReceivers.any { it.activityInfo.name == UnlockRefreshReceiver::class.java.name }
        )

        val widgetIntent = Intent("android.appwidget.action.APPWIDGET_UPDATE").setPackage(context.packageName)
        val widgetReceivers = pm.queryBroadcastReceivers(widgetIntent, PackageManager.GET_META_DATA)
        assertTrue("No app widget receiver should be registered", widgetReceivers.isEmpty())
    }
}
