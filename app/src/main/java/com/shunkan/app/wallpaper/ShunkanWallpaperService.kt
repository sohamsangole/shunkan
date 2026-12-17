package com.shunkan.app.wallpaper

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.Typeface
import android.service.wallpaper.WallpaperService
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.SurfaceHolder
import androidx.core.graphics.PathParser
import androidx.core.graphics.withTranslation
import com.shunkan.app.ShunkanApplication
import com.shunkan.app.data.ShunkanRepository
import com.shunkan.app.data.StrokeRepository
import com.shunkan.app.data.displayMeanings
import com.shunkan.app.data.displayReadings
import com.shunkan.app.data.local.entities.KanjiEntity
import com.shunkan.app.domain.StrokeEvaluator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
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
        private val strokeRepository: StrokeRepository by lazy {
            (applicationContext as? ShunkanApplication)?.strokeRepository
                ?: StrokeRepository(applicationContext)
        }

        private val renderer = KanjiWallpaperRenderer()

        @Volatile
        private var engineVisible: Boolean = false

        @Volatile
        private var cachedKanji: KanjiEntity? = null

        @Volatile
        private var cachedStrokes: List<String> = emptyList()

        private var preloadJob: Job? = null
        private var animJob: Job? = null

        private val screenEventReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_ON -> {
                        if (engineVisible) {
                            startStrokeAnimationOrLoad()
                        }
                    }

                    Intent.ACTION_SCREEN_OFF -> {
                        animJob?.cancel()
                        preloadCurrentKanji(drawStaticImmediately = true)
                    }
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
                    .map { Triple(it.currentKanjiId, it.showOnHomeScreen, it.darkMode) }
                    .distinctUntilChanged()
                    .collect { (kanjiId, _, _) ->
                        preloadCurrentKanji(
                            expectedId = kanjiId,
                            drawStaticImmediately = !engineVisible,
                            animateIfVisible = engineVisible
                        )
                    }
            }
        }

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            engineVisible = visible
            if (visible) {
                startStrokeAnimationOrLoad()
            } else {
                animJob?.cancel()
                // Keep static final kanji drawn on surface while hidden so next wake starts clean.
                drawStatic(cachedKanji, cachedStrokes)
            }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            drawFrame(holder, cachedKanji, cachedStrokes, progress = 1f)
        }

        override fun onSurfaceRedrawNeeded(holder: SurfaceHolder) {
            super.onSurfaceRedrawNeeded(holder)
            if (engineVisible) {
                startStrokeAnimationOrLoad()
            } else {
                preloadCurrentKanji(drawStaticImmediately = true)
            }
        }

        override fun onDestroy() {
            animJob?.cancel()
            preloadJob?.cancel()
            runCatching { applicationContext.unregisterReceiver(screenEventReceiver) }
            engineJob.cancel()
            super.onDestroy()
        }

        private fun preloadCurrentKanji(
            expectedId: String? = null,
            drawStaticImmediately: Boolean = false,
            animateIfVisible: Boolean = false
        ) {
            preloadJob?.cancel()
            preloadJob = engineScope.launch {
                val (kanji, strokes) = withContext(Dispatchers.IO) {
                    val entity = repository.ensureCurrentKanji()?.kanji
                    val paths = entity?.let { strokeRepository.strokesFor(it.character) }.orEmpty()
                    entity to paths
                }
                if (expectedId != null && kanji != null && kanji.id != expectedId) {
                    // Another update arrived while reading.
                    return@launch
                }
                cachedKanji = kanji
                cachedStrokes = strokes
                if (animateIfVisible && engineVisible) {
                    playStrokeAnimation(kanji, strokes)
                } else if (drawStaticImmediately) {
                    drawStatic(kanji, strokes)
                }
            }
        }

        private fun startStrokeAnimationOrLoad() {
            val kanji = cachedKanji
            val strokes = cachedStrokes
            if (kanji != null) {
                playStrokeAnimation(kanji, strokes)
                // Also verify in background if DataStore updated concurrently.
                engineScope.launch {
                    val latestId = withContext(Dispatchers.IO) { repository.userPrefs.currentKanjiId() }
                    if (latestId != null && latestId != kanji.id) {
                        preloadCurrentKanji(expectedId = latestId, animateIfVisible = true)
                    }
                }
            } else {
                preloadCurrentKanji(animateIfVisible = true)
            }
        }

        private fun playStrokeAnimation(kanji: KanjiEntity?, strokes: List<String>) {
            animJob?.cancel()
            if (kanji == null || strokes.isEmpty()) {
                drawStatic(kanji, strokes)
                return
            }

            animJob = engineScope.launch {
                val strokeCount = strokes.size.coerceAtLeast(1)
                // Deliberate slow pace (~750ms/stroke, min 1.1s) looping continuously while screen is on.
                val drawDurationMs = (strokeCount * 750L).coerceAtLeast(1100L)
                val preHoldMs = 300L
                val postHoldMs = 1100L

                while (isActive && engineVisible) {
                    drawFrame(surfaceHolder, kanji, strokes, progress = 0f)
                    delay(preHoldMs)

                    val startTime = System.nanoTime()
                    while (isActive && engineVisible) {
                        val elapsedMs = (System.nanoTime() - startTime) / 1_000_000L
                        val progress = (elapsedMs.toFloat() / drawDurationMs.toFloat()).coerceIn(0f, 1f)
                        drawFrame(surfaceHolder, kanji, strokes, progress)
                        if (progress >= 1f) break
                        delay(16L)
                    }

                    if (!isActive || !engineVisible) break
                    drawFrame(surfaceHolder, kanji, strokes, progress = 1f)
                    delay(postHoldMs)
                }
            }
        }

        private fun drawStatic(kanji: KanjiEntity?, strokes: List<String>) {
            drawFrame(surfaceHolder, kanji, strokes, progress = 1f)
        }

        private fun drawFrame(
            holder: SurfaceHolder,
            kanji: KanjiEntity?,
            strokes: List<String>,
            progress: Float
        ) {
            if (!holder.surface.isValid) return
            var canvas: Canvas? = null
            try {
                canvas = holder.lockCanvas()
                if (canvas != null) {
                    renderer.draw(canvas, kanji, strokes, progress)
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
    private val boldTypeface = Typeface.create("sans-serif", Typeface.BOLD)

    private val kanjiFallbackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = boldTypeface
    }

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val guideStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#242424")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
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

    // Cached parsed SVG paths per character so 60fps animation frames do zero string parsing.
    private var parsedChar: String? = null
    private var rawStrokePaths: List<Path> = emptyList()
    private val scaledStrokePaths = ArrayList<Path>()
    private val partialPath = Path()
    private val pathMeasure = PathMeasure()
    private val transformMatrix = Matrix()
    private var lastLayoutKey: String? = null

    fun draw(
        canvas: Canvas,
        kanji: KanjiEntity?,
        strokeData: List<String> = emptyList(),
        animationProgress: Float = 1f
    ) {
        val width = canvas.width.toFloat()
        val height = canvas.height.toFloat()
        if (width <= 0f || height <= 0f) return

        canvas.drawColor(Color.BLACK)

        if (kanji == null) {
            kanjiFallbackPaint.textSize = width * 0.26f
            canvas.drawText("瞬", width * 0.5f, height * 0.50f, kanjiFallbackPaint)
            readingPaint.textSize = width * 0.042f
            canvas.drawText("Preparing flashcards…", width * 0.5f, height * 0.58f, readingPaint)
            return
        }

        val kanjiSize = width * 0.48f
        val readings = kanji.displayReadings()
        val meaningsText = kanji.displayMeanings()

        readingPaint.textSize = width * 0.058f
        meaningPaint.textSize = width * 0.046f

        val gapKanjiToReading = width * 0.042f
        val gapReadingToMeaning = width * 0.024f

        val readingMetrics = readingPaint.fontMetrics
        val readingHeight = if (readings.isNotEmpty()) readingMetrics.descent - readingMetrics.ascent else 0f

        val maxMeaningWidth = (width * 0.84f).toInt().coerceAtLeast(1)
        val meaningLayout = if (meaningsText.isNotEmpty()) {
            StaticLayout.Builder
                .obtain(meaningsText, 0, meaningsText.length, meaningPaint, maxMeaningWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setMaxLines(3)
                .build()
        } else {
            null
        }
        val meaningHeight = meaningLayout?.height?.toFloat() ?: 0f

        val totalBlockHeight = kanjiSize +
            (if (readings.isNotEmpty()) gapKanjiToReading + readingHeight else 0f) +
            (if (meaningLayout != null) gapReadingToMeaning + meaningHeight else 0f)

        // Optical center of the lockscreen (below clock, centered horizontally & vertically).
        val blockTop = (height * 0.51f) - (totalBlockHeight / 2f)
        val kanjiLeft = (width - kanjiSize) / 2f
        val kanjiTop = blockTop

        if (strokeData.isNotEmpty()) {
            drawAnimatedStrokes(
                canvas = canvas,
                character = kanji.character,
                strokeData = strokeData,
                left = kanjiLeft,
                top = kanjiTop,
                size = kanjiSize,
                progress = animationProgress.coerceIn(0f, 1f)
            )
        } else {
            kanjiFallbackPaint.textSize = kanjiSize * 0.92f
            val metrics = kanjiFallbackPaint.fontMetrics
            val baseline = kanjiTop + kanjiSize / 2f - (metrics.ascent + metrics.descent) / 2f
            canvas.drawText(kanji.character, width * 0.5f, baseline, kanjiFallbackPaint)
        }

        var cursorY = kanjiTop + kanjiSize
        if (readings.isNotEmpty()) {
            cursorY += gapKanjiToReading
            val baselineY = cursorY - readingMetrics.ascent
            canvas.drawText(readings, width * 0.5f, baselineY, readingPaint)
            cursorY += readingHeight
        }

        if (meaningLayout != null) {
            cursorY += gapReadingToMeaning
            canvas.withTranslation(x = (width - maxMeaningWidth) / 2f, y = cursorY) {
                meaningLayout.draw(this)
            }
        }
    }

    private fun drawAnimatedStrokes(
        canvas: Canvas,
        character: String,
        strokeData: List<String>,
        left: Float,
        top: Float,
        size: Float,
        progress: Float
    ) {
        if (parsedChar != character || rawStrokePaths.size != strokeData.size) {
            parsedChar = character
            rawStrokePaths = strokeData.mapNotNull { d ->
                runCatching { PathParser.createPathFromPathData(d) }.getOrNull()
            }
            lastLayoutKey = null
        }

        val layoutKey = "$character:$left:$top:$size"
        if (lastLayoutKey != layoutKey) {
            lastLayoutKey = layoutKey
            val scale = size / StrokeEvaluator.VIEWBOX_SIZE
            transformMatrix.reset()
            transformMatrix.setScale(scale, scale)
            transformMatrix.postTranslate(left, top)

            scaledStrokePaths.clear()
            for (raw in rawStrokePaths) {
                val transformed = Path(raw)
                transformed.transform(transformMatrix)
                scaledStrokePaths.add(transformed)
            }
        }

        if (scaledStrokePaths.isEmpty()) return

        val strokeWidth = size * 0.056f
        strokePaint.strokeWidth = strokeWidth
        guideStrokePaint.strokeWidth = strokeWidth

        if (progress >= 1f) {
            for (path in scaledStrokePaths) {
                canvas.drawPath(path, strokePaint)
            }
            return
        }

        // Faint outline of full kanji so structure is visible immediately on wake.
        for (path in scaledStrokePaths) {
            canvas.drawPath(path, guideStrokePaint)
        }

        val total = scaledStrokePaths.size
        val scaledProgress = progress * total
        val activeIndex = scaledProgress.toInt().coerceIn(0, total - 1)
        val activeFraction = (scaledProgress - activeIndex).coerceIn(0f, 1f)

        for (i in 0 until activeIndex) {
            canvas.drawPath(scaledStrokePaths[i], strokePaint)
        }

        val activePath = scaledStrokePaths[activeIndex]
        pathMeasure.setPath(activePath, false)
        partialPath.reset()
        val length = pathMeasure.length
        if (length > 0f) {
            pathMeasure.getSegment(0f, length * activeFraction, partialPath, true)
            canvas.drawPath(partialPath, strokePaint)
        }
    }
}
