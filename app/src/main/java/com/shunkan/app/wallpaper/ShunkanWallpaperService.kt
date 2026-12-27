package com.shunkan.app.wallpaper

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.service.wallpaper.WallpaperService
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.SurfaceHolder
import androidx.core.graphics.withTranslation
import com.shunkan.app.data.ShunkanRepository
import com.shunkan.app.data.displayMeanings
import com.shunkan.app.data.displayReadings
import com.shunkan.app.data.local.entities.KanjiEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ShunkanWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = KanjiWallpaperEngine()

    inner class KanjiWallpaperEngine : Engine() {

        private val engineJob = SupervisorJob()
        private val engineScope = CoroutineScope(engineJob + Dispatchers.Main.immediate)

        private val repository: ShunkanRepository by lazy {
            ShunkanRepository.from(applicationContext)
        }

        private val renderer = KanjiWallpaperRenderer()

        @Volatile
        private var cachedDifficult: KanjiEntity? = null

        @Volatile
        private var cachedEasy: KanjiEntity? = null

        private var preloadJob: Job? = null

        private val screenEventReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_ON,
                    Intent.ACTION_SCREEN_OFF -> preloadCurrentPair()
                }
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)

            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            }
            applicationContext.registerReceiver(screenEventReceiver, filter, Context.RECEIVER_EXPORTED)

            engineScope.launch {
                repository.prefsFlow
                    .map { Triple(it.activeSetId, it.activePairIndex, it.currentKanjiId) }
                    .distinctUntilChanged()
                    .collect { (_, _, _) ->
                        preloadCurrentPair()
                    }
            }
        }

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            if (visible) {
                if (cachedDifficult != null && cachedEasy != null) {
                    drawStatic()
                } else {
                    preloadCurrentPair()
                }
            }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            drawStatic()
        }

        override fun onSurfaceRedrawNeeded(holder: SurfaceHolder) {
            super.onSurfaceRedrawNeeded(holder)
            if (cachedDifficult != null && cachedEasy != null) {
                drawStatic()
            } else {
                preloadCurrentPair()
            }
        }

        override fun onDestroy() {
            preloadJob?.cancel()
            runCatching { applicationContext.unregisterReceiver(screenEventReceiver) }
            engineJob.cancel()
            super.onDestroy()
        }

        private fun preloadCurrentPair() {
            preloadJob?.cancel()
            preloadJob = engineScope.launch {
                val state = withContext(Dispatchers.IO) {
                    repository.ensureActiveSetState()
                }
                cachedDifficult = state?.pair?.difficult
                cachedEasy = state?.pair?.easy
                drawStatic()
            }
        }

        private fun drawStatic() {
            val holder = surfaceHolder
            if (!holder.surface.isValid) return
            var canvas: Canvas? = null
            try {
                canvas = holder.lockCanvas()
                if (canvas != null) {
                    val diff = cachedDifficult
                    val easy = cachedEasy
                    if (diff != null && easy != null && easy.id != diff.id) {
                        renderer.drawPair(canvas = canvas, difficult = diff, easy = easy)
                    } else {
                        renderer.draw(canvas = canvas, kanji = diff)
                    }
                }
            } finally {
                if (canvas != null) {
                    runCatching { holder.unlockCanvasAndPost(canvas) }
                }
            }
        }
    }
}

internal class KanjiWallpaperRenderer {
    private val baseTypeface = Typeface.create("sans-serif", Typeface.NORMAL)

    private val kanjiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = baseTypeface
    }

    private val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#222226")
        strokeWidth = 2f
    }

    private val readingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#B8B8B8")
        textAlign = Paint.Align.CENTER
        typeface = baseTypeface
    }

    private val meaningPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E8E8E8")
        typeface = baseTypeface
    }

    /**
     * Draws two clean static white kanji stacked vertically: Difficult on top, Easy on the bottom.
     */
    fun drawPair(
        canvas: Canvas,
        difficult: KanjiEntity,
        easy: KanjiEntity
    ) {
        val width = canvas.width.toFloat()
        val height = canvas.height.toFloat()
        if (width <= 0f || height <= 0f) return

        canvas.drawColor(Color.BLACK)

        val kanjiSize = width * 0.42f
        val readingSize = width * 0.052f
        val meaningSize = width * 0.044f
        val gapKanjiToReading = width * 0.020f
        val gapReadingToMeaning = width * 0.014f
        val pairGap = height * 0.064f

        val diffHeight = measureBlockHeight(
            kanji = difficult,
            width = width,
            kanjiSize = kanjiSize,
            readingSize = readingSize,
            meaningSize = meaningSize,
            gapKanjiToReading = gapKanjiToReading,
            gapReadingToMeaning = gapReadingToMeaning
        )
        val easyHeight = measureBlockHeight(
            kanji = easy,
            width = width,
            kanjiSize = kanjiSize,
            readingSize = readingSize,
            meaningSize = meaningSize,
            gapKanjiToReading = gapKanjiToReading,
            gapReadingToMeaning = gapReadingToMeaning
        )

        val totalHeight = diffHeight + pairGap + easyHeight
        val topStart = (height * 0.54f) - (totalHeight / 2f)

        drawBlock(
            canvas = canvas,
            kanji = difficult,
            topY = topStart,
            width = width,
            kanjiSize = kanjiSize,
            readingSize = readingSize,
            meaningSize = meaningSize,
            gapKanjiToReading = gapKanjiToReading,
            gapReadingToMeaning = gapReadingToMeaning
        )

        val dividerY = topStart + diffHeight + (pairGap / 2f)
        canvas.drawLine(width * 0.34f, dividerY, width * 0.66f, dividerY, dividerPaint)

        drawBlock(
            canvas = canvas,
            kanji = easy,
            topY = topStart + diffHeight + pairGap,
            width = width,
            kanjiSize = kanjiSize,
            readingSize = readingSize,
            meaningSize = meaningSize,
            gapKanjiToReading = gapKanjiToReading,
            gapReadingToMeaning = gapReadingToMeaning
        )
    }

    fun draw(canvas: Canvas, kanji: KanjiEntity?) {
        val width = canvas.width.toFloat()
        val height = canvas.height.toFloat()
        if (width <= 0f || height <= 0f) return

        canvas.drawColor(Color.BLACK)

        if (kanji == null) {
            kanjiPaint.textSize = width * 0.26f
            canvas.drawText("瞬", width * 0.5f, height * 0.50f, kanjiPaint)
            readingPaint.textSize = width * 0.042f
            canvas.drawText("Preparing flashcards…", width * 0.5f, height * 0.58f, readingPaint)
            return
        }

        val kanjiSize = width * 0.52f
        val readingSize = width * 0.060f
        val meaningSize = width * 0.048f
        val gapKanjiToReading = width * 0.028f
        val gapReadingToMeaning = width * 0.018f

        val totalBlockHeight = measureBlockHeight(
            kanji = kanji,
            width = width,
            kanjiSize = kanjiSize,
            readingSize = readingSize,
            meaningSize = meaningSize,
            gapKanjiToReading = gapKanjiToReading,
            gapReadingToMeaning = gapReadingToMeaning
        )

        val blockTop = (height * 0.52f) - (totalBlockHeight / 2f)
        drawBlock(
            canvas = canvas,
            kanji = kanji,
            topY = blockTop,
            width = width,
            kanjiSize = kanjiSize,
            readingSize = readingSize,
            meaningSize = meaningSize,
            gapKanjiToReading = gapKanjiToReading,
            gapReadingToMeaning = gapReadingToMeaning
        )
    }

    private fun measureBlockHeight(
        kanji: KanjiEntity,
        width: Float,
        kanjiSize: Float,
        readingSize: Float,
        meaningSize: Float,
        gapKanjiToReading: Float,
        gapReadingToMeaning: Float
    ): Float {
        readingPaint.textSize = readingSize
        meaningPaint.textSize = meaningSize

        val readings = kanji.displayReadings()
        val meaningsText = kanji.displayMeanings()
        val readingMetrics = readingPaint.fontMetrics
        val readingHeight = if (readings.isNotEmpty()) readingMetrics.descent - readingMetrics.ascent else 0f

        val maxMeaningWidth = (width * 0.84f).toInt().coerceAtLeast(1)
        val meaningHeight = if (meaningsText.isNotEmpty()) {
            StaticLayout.Builder
                .obtain(meaningsText, 0, meaningsText.length, meaningPaint, maxMeaningWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setMaxLines(2)
                .build()
                .height
                .toFloat()
        } else {
            0f
        }

        return kanjiSize +
            (if (readings.isNotEmpty()) gapKanjiToReading + readingHeight else 0f) +
            (if (meaningHeight > 0f) gapReadingToMeaning + meaningHeight else 0f)
    }

    private fun drawBlock(
        canvas: Canvas,
        kanji: KanjiEntity,
        topY: Float,
        width: Float,
        kanjiSize: Float,
        readingSize: Float,
        meaningSize: Float,
        gapKanjiToReading: Float,
        gapReadingToMeaning: Float
    ) {
        kanjiPaint.textSize = kanjiSize
        val metrics = kanjiPaint.fontMetrics
        val baseline = topY + kanjiSize / 2f - (metrics.ascent + metrics.descent) / 2f
        canvas.drawText(kanji.character, width * 0.5f, baseline, kanjiPaint)

        readingPaint.textSize = readingSize
        meaningPaint.textSize = meaningSize
        val readings = kanji.displayReadings()
        val meaningsText = kanji.displayMeanings()
        val readingMetrics = readingPaint.fontMetrics

        var cursorY = topY + kanjiSize
        if (readings.isNotEmpty()) {
            cursorY += gapKanjiToReading
            val baselineY = cursorY - readingMetrics.ascent
            canvas.drawText(readings, width * 0.5f, baselineY, readingPaint)
            cursorY += readingMetrics.descent - readingMetrics.ascent
        }

        if (meaningsText.isNotEmpty()) {
            val maxMeaningWidth = (width * 0.84f).toInt().coerceAtLeast(1)
            val meaningLayout = StaticLayout.Builder
                .obtain(meaningsText, 0, meaningsText.length, meaningPaint, maxMeaningWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setMaxLines(2)
                .build()
            cursorY += gapReadingToMeaning
            canvas.withTranslation(x = (width - maxMeaningWidth) / 2f, y = cursorY) {
                meaningLayout.draw(this)
            }
        }
    }
}
