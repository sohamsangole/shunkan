package com.shunkan.app.surfaces

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.service.wallpaper.WallpaperService
import androidx.test.core.app.ApplicationProvider
import com.shunkan.app.R
import com.shunkan.app.data.local.entities.KanjiEntity
import com.shunkan.app.receiver.UnlockRefreshReceiver
import com.shunkan.app.wallpaper.KanjiWallpaperRenderer
import com.shunkan.app.wallpaper.ShunkanWallpaperService
import com.shunkan.app.widget.ShunkanWidgetReceiver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DisplaySurfacesTest {

    @Test
    fun wallpaperRendererDrawsKanjiEmptyKunyomiAndPlaceholderWithoutErrors() {
        val renderer = KanjiWallpaperRenderer()
        val bitmap = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Placeholder before DB finishes seeding
        renderer.draw(canvas, null)

        // Normal kanji with kunyomi & animated strokes at 50% and 100% progress
        val eat = KanjiEntity(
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
        val sampleStrokes = listOf(
            "M52.75,10.5c0.11,0.98-0.16,2.64-0.97,3.93C44.5,25.88,31.12,41.62,14,52.25",
            "M52.75,15.5c5.88,4.62,22.88,18.25,33.75,25.5c3.05,2.03,6.75,3.75,9.75,4.62"
        )
        renderer.draw(canvas, eat, strokeData = sampleStrokes, animationProgress = 0.5f)
        renderer.draw(canvas, eat, strokeData = sampleStrokes, animationProgress = 1.0f)

        // Kanji with empty kunyomi (falls back to onyomi)
        val spirit = eat.copy(
            id = "k_099",
            character = "気",
            onyomi = listOf("き", "け"),
            kunyomi = emptyList()
        )
        renderer.draw(canvas, spirit)

        // Zero-sized canvas guard
        val emptyBitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        renderer.draw(Canvas(emptyBitmap), eat)

        bitmap.recycle()
        emptyBitmap.recycle()
    }

    @Test
    fun manifestAndXmlRegisterWallpaperWidgetAndUnlockReceiver() {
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

        val widgetIntent = Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE).setPackage(context.packageName)
        val widgetReceivers = pm.queryBroadcastReceivers(widgetIntent, PackageManager.GET_META_DATA)
        val widgetReceiver = widgetReceivers.firstOrNull {
            it.activityInfo.name == ShunkanWidgetReceiver::class.java.name
        }
        assertNotNull("ShunkanWidgetReceiver must be registered in manifest", widgetReceiver)
        assertEquals(
            R.xml.shunkan_widget_info,
            widgetReceiver!!.activityInfo.metaData.getInt(AppWidgetManager.META_DATA_APPWIDGET_PROVIDER)
        )

        val unlockIntent = Intent(Intent.ACTION_USER_PRESENT).setPackage(context.packageName)
        val unlockReceivers = pm.queryBroadcastReceivers(unlockIntent, 0)
        assertTrue(
            "UnlockRefreshReceiver must be registered for USER_PRESENT",
            unlockReceivers.any { it.activityInfo.name == UnlockRefreshReceiver::class.java.name }
        )

        // Inspect compiled res/xml/shunkan_widget_info.xml attributes
        val parser = context.resources.getXml(R.xml.shunkan_widget_info)
        var foundProviderTag = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "appwidget-provider") {
                foundProviderTag = true
                val ns = "http://schemas.android.com/apk/res/android"
                assertEquals("0", parser.getAttributeValue(ns, "updatePeriodMillis"))
                // android:widgetCategory="keyguard|home_screen" compiles to bitmask 3 (1 | 2)
                val categoryAttr = parser.getAttributeValue(ns, "widgetCategory")
                assertTrue(
                    "Expected widgetCategory keyguard|home_screen (3), got $categoryAttr",
                    categoryAttr == "3" || categoryAttr == "0x3" || categoryAttr == "keyguard|home_screen"
                )
            }
            event = parser.next()
        }
        parser.close()
        assertTrue(foundProviderTag)
    }
}
