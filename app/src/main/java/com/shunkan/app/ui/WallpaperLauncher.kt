package com.shunkan.app.ui

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.shunkan.app.wallpaper.ShunkanWallpaperService

fun launchLiveWallpaperPicker(context: Context): Boolean {
    val component = ComponentName(context, ShunkanWallpaperService::class.java)
    val directIntent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
        putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    if (directIntent.resolveActivity(context.packageManager) != null) {
        return runCatching { context.startActivity(directIntent) }.isSuccess
    }
    val fallbackIntent = Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return runCatching { context.startActivity(fallbackIntent) }.isSuccess
}
