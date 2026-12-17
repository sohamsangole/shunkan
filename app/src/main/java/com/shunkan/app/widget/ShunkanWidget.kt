package com.shunkan.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.shunkan.app.MainActivity
import com.shunkan.app.data.ShunkanRepository
import com.shunkan.app.data.displayMeanings
import com.shunkan.app.data.displayReadings
import com.shunkan.app.data.local.entities.KanjiEntity

class ShunkanWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val kanji = ShunkanRepository.from(context).ensureCurrentKanji()?.kanji
        provideContent {
            GlanceTheme {
                WidgetContent(kanji)
            }
        }
    }

    companion object {
        suspend fun updateAll(context: Context) {
            val manager = GlanceAppWidgetManager(context)
            val ids = manager.getGlanceIds(ShunkanWidget::class.java)
            if (ids.isEmpty()) return
            val widget = ShunkanWidget()
            ids.forEach { id ->
                widget.update(context, id)
            }
        }
    }
}

@Composable
private fun WidgetContent(kanji: KanjiEntity?) {
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ColorProvider(Color(0xFF000000)))
            .clickable(actionStartActivity<MainActivity>())
            .padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        if (kanji == null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "瞬",
                    style = TextStyle(
                        fontSize = 40.sp,
                        fontWeight = FontWeight.Bold,
                        color = ColorProvider(Color.White)
                    )
                )
                Spacer(modifier = GlanceModifier.height(4.dp))
                Text(
                    text = "Preparing flashcards…",
                    style = TextStyle(
                        fontSize = 12.sp,
                        color = ColorProvider(Color(0xFFB0B0B0))
                    )
                )
            }
            return@Box
        }

        Column(
            modifier = GlanceModifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = GlanceModifier.fillMaxWidth(),
                contentAlignment = Alignment.TopEnd
            ) {
                Text(
                    text = kanji.jlpt.uppercase(),
                    style = TextStyle(
                        fontSize = 10.sp,
                        color = ColorProvider(Color(0xFF666666))
                    )
                )
            }

            Text(
                text = kanji.character,
                style = TextStyle(
                    fontSize = 48.sp,
                    fontWeight = FontWeight.Bold,
                    color = ColorProvider(Color.White),
                    textAlign = TextAlign.Center
                ),
                maxLines = 1
            )

            val readings = kanji.displayReadings()
            if (readings.isNotEmpty()) {
                Spacer(modifier = GlanceModifier.height(2.dp))
                Text(
                    text = readings,
                    style = TextStyle(
                        fontSize = 14.sp,
                        color = ColorProvider(Color(0xFFB0B0B0)),
                        textAlign = TextAlign.Center
                    ),
                    maxLines = 1
                )
            }

            val meanings = kanji.displayMeanings()
            if (meanings.isNotEmpty()) {
                Spacer(modifier = GlanceModifier.height(4.dp))
                Text(
                    text = meanings,
                    style = TextStyle(
                        fontSize = 12.sp,
                        color = ColorProvider(Color(0xFFE0E0E0)),
                        textAlign = TextAlign.Center
                    ),
                    maxLines = 2
                )
            }
        }
    }
}
