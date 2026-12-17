package com.shunkan.app.ui.practice

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.PathParser
import com.shunkan.app.data.displayMeanings
import com.shunkan.app.data.displayReadings
import com.shunkan.app.data.local.entities.KanjiEntity
import com.shunkan.app.domain.StrokeEvaluator
import com.shunkan.app.domain.StrokePoint
import com.shunkan.app.domain.SvgPathSampler
import com.shunkan.app.ui.components.AnimatedKanjiStrokes
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

enum class PracticeMode(val label: String) {
    GUIDED("Practice"),
    TEST("Memory Test")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StrokePracticeScreen(
    kanji: KanjiEntity?,
    strokeData: List<String>,
    streak: Int,
    onStreakChange: (Int) -> Unit,
    onPickNextPracticeKanji: () -> Unit
) {
    var mode by remember { mutableStateOf(PracticeMode.GUIDED) }
    var currentStrokeIndex by remember(kanji?.id, mode) { mutableIntStateOf(0) }
    var showDemoAnimation by remember(kanji?.id, mode) { mutableStateOf(false) }
    var demoTrigger by remember(kanji?.id, mode) { mutableIntStateOf(0) }
    var peekHint by remember(kanji?.id, mode) { mutableStateOf(false) }
    var feedback by remember(kanji?.id, mode) { mutableStateOf<String?>(null) }
    var feedbackError by remember(kanji?.id, mode) { mutableStateOf(false) }
    var attemptsOnCurrentStroke by remember(kanji?.id, mode) { mutableIntStateOf(0) }
    var scoredThisCard by remember(kanji?.id) { mutableStateOf(false) }
    val strokeScores = remember(kanji?.id, mode) { mutableStateListOf<Int>() }
    val activeDragPoints = remember(kanji?.id, mode) { mutableStateListOf<StrokePoint>() }

    val primary = MaterialTheme.colorScheme.primary

    LaunchedEffect(peekHint) {
        if (peekHint) {
            delay(1600L)
            peekHint = false
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                title = {
                    Text(
                        text = "Stroke Studio",
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.3).sp
                    )
                },
                actions = {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.padding(end = 16.dp)
                    ) {
                        Text(
                            text = "Streak: $streak",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                PracticeMode.entries.forEachIndexed { idx, entry ->
                    SegmentedButton(
                        selected = mode == entry,
                        onClick = { mode = entry },
                        shape = SegmentedButtonDefaults.itemShape(
                            index = idx,
                            count = PracticeMode.entries.size
                        ),
                        label = { Text(entry.label) }
                    )
                }
            }

            if (kanji == null || strokeData.isEmpty()) {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Text(
                        text = "Loading stroke data...",
                        modifier = Modifier.padding(20.dp),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                return@Column
            }

            val totalStrokes = strokeData.size
            val completed = currentStrokeIndex >= totalStrokes

            Card(
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    LinearProgressIndicator(
                        progress = { currentStrokeIndex.toFloat() / totalStrokes.toFloat() },
                        color = primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            val reading = kanji.displayReadings()
                            if (reading.isNotEmpty()) {
                                Text(
                                    text = reading,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = kanji.displayMeanings(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (completed) {
                                    "Completed - $totalStrokes / $totalStrokes strokes"
                                } else {
                                    "Stroke ${currentStrokeIndex + 1} of $totalStrokes - ${kanji.jlpt.uppercase()}"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = primary,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        if (mode == PracticeMode.GUIDED || completed) {
                            Text(
                                text = kanji.character,
                                fontSize = 44.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(start = 12.dp)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .padding(start = 12.dp)
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "?",
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Drawing / Animation Pad
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xFF060608))
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(24.dp)),
                contentAlignment = Alignment.Center
            ) {
                PracticeGridOverlay(modifier = Modifier.fillMaxSize())

                if (showDemoAnimation) {
                    AnimatedKanjiStrokes(
                        character = kanji.character,
                        strokeData = strokeData,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(18.dp),
                        strokeColor = Color.White,
                        guideColor = Color(0xFF242429),
                        numberColor = primary,
                        animate = true,
                        loop = true,
                        replayTrigger = demoTrigger,
                        showStrokeNumbers = true
                    )
                } else {
                    androidx.compose.runtime.key(kanji.id, mode) {
                        StrokeCanvasPad(
                            character = kanji.character,
                            strokeData = strokeData,
                            completedStrokeCount = currentStrokeIndex,
                            accentColor = primary,
                            showFullGhost = mode == PracticeMode.GUIDED || peekHint || completed,
                            showActiveGuide = mode == PracticeMode.GUIDED || peekHint || attemptsOnCurrentStroke >= 2,
                            activeDragPoints = activeDragPoints,
                            onDragStart = { pt ->
                                if (!completed) {
                                    activeDragPoints.clear()
                                    activeDragPoints.add(pt)
                                }
                            },
                            onDragPoint = { pt ->
                                if (!completed) {
                                    activeDragPoints.add(pt)
                                }
                            },
                            onDragEnd = {
                                if (!completed && activeDragPoints.isNotEmpty()) {
                                    val target = strokeData[currentStrokeIndex]
                                    val eval = StrokeEvaluator.evaluate(
                                        userStroke = activeDragPoints.toList(),
                                        targetSvgPath = target,
                                        relaxedForMemoryTest = (mode == PracticeMode.TEST)
                                    )
                                    activeDragPoints.clear()

                                    if (eval.accepted) {
                                        strokeScores.add(eval.score)
                                        currentStrokeIndex++
                                        attemptsOnCurrentStroke = 0
                                        feedbackError = false
                                        if (currentStrokeIndex >= totalStrokes) {
                                            val avg = strokeScores.average().roundToInt()
                                            if (!scoredThisCard) {
                                                scoredThisCard = true
                                                onStreakChange(streak + 1)
                                            }
                                            feedback = "Completed ${kanji.character} - Accuracy $avg%"
                                        } else {
                                            feedback = eval.feedback
                                        }
                                    } else {
                                        attemptsOnCurrentStroke++
                                        feedbackError = true
                                        feedback = eval.feedback
                                    }
                                } else {
                                    activeDragPoints.clear()
                                }
                            }
                        )
                    }
                }
            }

            feedback?.let { message ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (feedbackError) MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                        else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = if (feedbackError) MaterialTheme.colorScheme.error else primary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        currentStrokeIndex = 0
                        strokeScores.clear()
                        activeDragPoints.clear()
                        feedback = null
                        feedbackError = false
                        attemptsOnCurrentStroke = 0
                        showDemoAnimation = false
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .size(18.dp)
                    )
                    Text("Reset")
                }

                if (mode == PracticeMode.GUIDED) {
                    OutlinedButton(
                        onClick = {
                            if (showDemoAnimation) {
                                demoTrigger++
                            } else {
                                showDemoAnimation = true
                                demoTrigger++
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier
                                .padding(end = 4.dp)
                                .size(18.dp)
                        )
                        Text(if (showDemoAnimation) "Restart" else "Animate")
                    }
                } else {
                    OutlinedButton(
                        onClick = {
                            showDemoAnimation = false
                            peekHint = true
                            if (!completed && streak > 0) {
                                onStreakChange(0)
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Peek Hint")
                    }
                }
            }

            Button(
                onClick = {
                    if (mode == PracticeMode.TEST && currentStrokeIndex > 0 && !completed && streak > 0) {
                        onStreakChange(0)
                    }
                    onPickNextPracticeKanji()
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (completed) "Next Kanji" else "Switch Kanji")
            }

            if (showDemoAnimation) {
                OutlinedButton(
                    onClick = { showDemoAnimation = false },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Back to Drawing")
                }
            }
        }
    }
}

@Composable
private fun PracticeGridOverlay(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 12f), 0f)
        val gridColor = Color(0xFF232329)
        drawLine(
            color = gridColor,
            start = Offset(size.width / 2f, 0f),
            end = Offset(size.width / 2f, size.height),
            strokeWidth = 2f,
            pathEffect = dash
        )
        drawLine(
            color = gridColor,
            start = Offset(0f, size.height / 2f),
            end = Offset(size.width, size.height / 2f),
            strokeWidth = 2f,
            pathEffect = dash
        )
    }
}

@Composable
private fun StrokeCanvasPad(
    character: String,
    strokeData: List<String>,
    completedStrokeCount: Int,
    accentColor: Color,
    showFullGhost: Boolean,
    showActiveGuide: Boolean,
    activeDragPoints: List<StrokePoint>,
    onDragStart: (StrokePoint) -> Unit,
    onDragPoint: (StrokePoint) -> Unit,
    onDragEnd: () -> Unit
) {
    val rawPaths = remember(character, strokeData) {
        strokeData.mapNotNull { d ->
            runCatching { PathParser.createPathFromPathData(d) }.getOrNull()
        }
    }
    val startDots = remember(character, strokeData) {
        strokeData.map { d -> SvgPathSampler.sample(d, pointsPerSegment = 2).firstOrNull() }
    }

    val ghostPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#242429")
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    }
    val activeGuidePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    }
    val completedPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    }
    val dotPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
    }
    val numberPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
        }
    }
    val matrix = remember { Matrix() }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .padding(18.dp)
            .pointerInput(character, completedStrokeCount) {
                val side = minOf(size.width, size.height).toFloat().coerceAtLeast(1f)
                val ox = (size.width - side) / 2f
                val oy = (size.height - side) / 2f

                fun toViewBox(offset: Offset): StrokePoint = StrokePoint(
                    x = ((offset.x - ox) / side * StrokeEvaluator.VIEWBOX_SIZE).coerceIn(-10f, 119f),
                    y = ((offset.y - oy) / side * StrokeEvaluator.VIEWBOX_SIZE).coerceIn(-10f, 119f)
                )

                detectDragGestures(
                    onDragStart = { offset -> onDragStart(toViewBox(offset)) },
                    onDrag = { change, _ ->
                        change.consume()
                        onDragPoint(toViewBox(change.position))
                    },
                    onDragEnd = onDragEnd,
                    onDragCancel = onDragEnd
                )
            }
    ) {
        val boxSize = minOf(size.width, size.height)
        if (boxSize <= 0f) return@Canvas

        val offsetX = (size.width - boxSize) / 2f
        val offsetY = (size.height - boxSize) / 2f
        val scale = boxSize / StrokeEvaluator.VIEWBOX_SIZE
        val strokeWidth = boxSize * 0.058f

        matrix.reset()
        matrix.setScale(scale, scale)
        matrix.postTranslate(offsetX, offsetY)

        ghostPaint.strokeWidth = strokeWidth
        activeGuidePaint.color = accentColor.copy(alpha = 0.34f).toArgb()
        activeGuidePaint.strokeWidth = strokeWidth * 1.05f
        completedPaint.strokeWidth = strokeWidth
        dotPaint.color = accentColor.toArgb()
        numberPaint.color = accentColor.toArgb()

        drawIntoCanvas { canvas ->
            val nativeCanvas = canvas.nativeCanvas

            if (showFullGhost) {
                for (i in completedStrokeCount until rawPaths.size) {
                    val path = Path(rawPaths[i]).apply { transform(matrix) }
                    nativeCanvas.drawPath(path, ghostPaint)
                }
            }

            if (showActiveGuide && completedStrokeCount in rawPaths.indices) {
                val guidePath = Path(rawPaths[completedStrokeCount]).apply { transform(matrix) }
                nativeCanvas.drawPath(guidePath, activeGuidePaint)

                startDots.getOrNull(completedStrokeCount)?.let { pt ->
                    val cx = offsetX + pt.x * scale
                    val cy = offsetY + pt.y * scale
                    nativeCanvas.drawCircle(cx, cy, strokeWidth * 0.55f, dotPaint)
                    numberPaint.textSize = (boxSize * 0.055f).coerceAtLeast(18f)
                    nativeCanvas.drawText(
                        "${completedStrokeCount + 1}",
                        cx,
                        (cy - strokeWidth * 0.9f).coerceAtLeast(numberPaint.textSize),
                        numberPaint
                    )
                }
            }

            for (i in 0 until minOf(completedStrokeCount, rawPaths.size)) {
                val path = Path(rawPaths[i]).apply { transform(matrix) }
                nativeCanvas.drawPath(path, completedPaint)
            }
        }

        if (activeDragPoints.size >= 2) {
            val dragPath = androidx.compose.ui.graphics.Path().apply {
                val first = activeDragPoints.first()
                moveTo(offsetX + first.x * scale, offsetY + first.y * scale)
                for (idx in 1 until activeDragPoints.size) {
                    val p = activeDragPoints[idx]
                    lineTo(offsetX + p.x * scale, offsetY + p.y * scale)
                }
            }
            drawPath(
                path = dragPath,
                color = accentColor,
                style = Stroke(
                    width = strokeWidth,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }
    }
}
