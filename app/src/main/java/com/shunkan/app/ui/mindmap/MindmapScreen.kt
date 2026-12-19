package com.shunkan.app.ui.mindmap

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.shunkan.app.data.ShunkanRepository
import com.shunkan.app.data.StrokeRepository
import com.shunkan.app.data.mindmap.HydratedMindmapNode
import com.shunkan.app.data.mindmap.MindmapBase
import com.shunkan.app.data.mindmap.MindmapEdge
import com.shunkan.app.data.mindmap.MindmapLevelData
import com.shunkan.app.data.mindmap.MindmapRepository
import com.shunkan.app.domain.JlptLevel
import com.shunkan.app.domain.MindmapLayoutEngine
import com.shunkan.app.domain.MindmapLayoutResult
import com.shunkan.app.ui.components.AnimatedKanjiStrokes
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MIN_ZOOM = 0.30f
private const val MAX_ZOOM = 2.40f
private const val LOD_LABEL_MIN_ZOOM = 0.55f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MindmapScreen(
    selectedLevel: JlptLevel,
    selectedTreeIndex: Int,
    onSelectLevel: (JlptLevel) -> Unit,
    onSelectTreeIndex: (Int) -> Unit,
    availableCounts: Map<JlptLevel, Int>,
    repository: ShunkanRepository,
    mindmapRepository: MindmapRepository,
    strokeRepository: StrokeRepository
) {
    var levelMenuExpanded by remember { mutableStateOf(false) }
    var radicalMenuExpanded by remember { mutableStateOf(false) }

    var levelData by remember { mutableStateOf<MindmapLevelData?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }

    var highlightedId by remember(selectedLevel) { mutableStateOf<String?>(null) }
    var popupNodeId by remember(selectedLevel) { mutableStateOf<String?>(null) }

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember(selectedLevel) { mutableFloatStateOf(1f) }
    var pan by remember(selectedLevel) { mutableStateOf(Offset.Zero) }
    var centeredTreeKey by remember(selectedLevel) { mutableStateOf<Pair<Int, IntSize>?>(null) }

    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    var cameraAnimJob by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(selectedLevel) {
        isLoading = true
        loadError = null
        levelData = null
        if (!mindmapRepository.supportsLevel(selectedLevel)) {
            isLoading = false
            return@LaunchedEffect
        }
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val allKanji = repository.allKanjiWithExamples()
                mindmapRepository.loadLevel(selectedLevel, allKanji)
            }
        }
        result.onSuccess { loaded ->
            levelData = loaded
            isLoading = false
        }.onFailure { err ->
            loadError = err.message ?: "Failed to load mind map"
            isLoading = false
        }
    }

    val safeTreeIdx = remember(levelData, selectedTreeIndex) {
        val count = levelData?.trees?.size ?: 0
        if (count == 0) 0 else selectedTreeIndex.coerceIn(0, count - 1)
    }
    val currentTree = remember(levelData, safeTreeIdx) {
        levelData?.trees?.getOrNull(safeTreeIdx)
    }
    val layoutResult = remember(currentTree) {
        currentTree?.let { MindmapLayoutEngine.layoutTree(it) }
    }

    fun computeFitCamera(layout: MindmapLayoutResult): Pair<Offset, Float> {
        if (viewportSize.width <= 0 || viewportSize.height <= 0) return Offset.Zero to 1f
        val vw = viewportSize.width.toFloat()
        val vh = viewportSize.height.toFloat()
        val worldW = layout.worldWidth * density
        val worldH = layout.worldHeight * density
        if (worldW <= 0f || worldH <= 0f) return Offset.Zero to 1f
        val pad = 20f * density
        val fitZoom = min((vw - pad * 2f) / worldW, (vh - pad * 2f) / worldH)
            .coerceIn(0.45f, 1.15f)
        val fitPan = Offset(
            x = (vw - worldW * fitZoom) / 2f,
            y = (vh - worldH * fitZoom) / 2f
        )
        return fitPan to fitZoom
    }

    fun animateCameraTo(targetPan: Offset, targetZoom: Float) {
        cameraAnimJob?.cancel()
        val startPan = pan
        val startZoom = zoom
        cameraAnimJob = scope.launch {
            val anim = Animatable(0f)
            anim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 250, easing = FastOutSlowInEasing)
            ) {
                val t = value
                zoom = lerp(startZoom, targetZoom, t)
                pan = Offset(
                    x = lerp(startPan.x, targetPan.x, t),
                    y = lerp(startPan.y, targetPan.y, t)
                )
            }
        }
    }

    fun centerNodeInViewport(nodeId: String, layout: MindmapLayoutResult, targetZoom: Float, animate: Boolean = true) {
        val placed = layout.nodes[nodeId] ?: return
        if (viewportSize.width <= 0 || viewportSize.height <= 0) return
        val clampedZoom = targetZoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        val targetPan = Offset(
            x = viewportSize.width / 2f - placed.x * density * clampedZoom,
            y = viewportSize.height / 2f - placed.y * density * clampedZoom
        )
        if (animate) {
            animateCameraTo(targetPan, clampedZoom)
        } else {
            cameraAnimJob?.cancel()
            zoom = clampedZoom
            pan = targetPan
        }
    }

    // Center single radical tree on initial open, radical change, or viewport resize
    LaunchedEffect(safeTreeIdx, layoutResult, viewportSize) {
        val layout = layoutResult ?: return@LaunchedEffect
        if (viewportSize.width > 0 && viewportSize.height > 0) {
            val key = safeTreeIdx to viewportSize
            if (centeredTreeKey != key) {
                val (fitPan, fitZoom) = computeFitCamera(layout)
                cameraAnimJob?.cancel()
                zoom = fitZoom
                pan = fitPan
                centeredTreeKey = key
            }
        }
    }

    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.background.luminance() < 0.5f

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        containerColor = colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colorScheme.background
                ),
                title = {
                    Text(
                        text = "Mindmap",
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.3).sp,
                        maxLines = 1
                    )
                },
                actions = {
                    val data = levelData
                    val activeTree = currentTree
                    if (data != null && activeTree != null) {
                        val summaries = remember(data) { data.trees.map { data.summaryFor(it) } }
                        val activeSummary = summaries.getOrNull(safeTreeIdx)
                        if (activeSummary != null) {
                            Box(modifier = Modifier.padding(end = 8.dp)) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = colorScheme.surface,
                                    border = BorderStroke(1.dp, colorScheme.outline),
                                    modifier = Modifier
                                        .widthIn(max = 170.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { radicalMenuExpanded = true }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = "${activeSummary.glyph} · ${activeSummary.label}",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Medium,
                                            color = colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Text(
                                            text = "▾",
                                            fontSize = 12.sp,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                DropdownMenu(
                                    expanded = radicalMenuExpanded,
                                    onDismissRequest = { radicalMenuExpanded = false },
                                    modifier = Modifier.heightIn(max = 380.dp)
                                ) {
                                    summaries.forEachIndexed { idx, summary ->
                                        val isSel = idx == safeTreeIdx
                                        DropdownMenuItem(
                                            onClick = {
                                                radicalMenuExpanded = false
                                                highlightedId = null
                                                popupNodeId = null
                                                onSelectTreeIndex(idx)
                                            },
                                            text = {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = "${summary.glyph} · ${summary.label} (${summary.kanjiCount})",
                                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                                        color = if (isSel) colorScheme.primary else colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false)
                                                    )
                                                    if (isSel) {
                                                        Spacer(modifier = Modifier.width(10.dp))
                                                        Text("✓", color = colorScheme.primary, fontWeight = FontWeight.Bold)
                                                    }
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Tab-scoped Level Dropdown
                    Box(modifier = Modifier.padding(end = 12.dp)) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = colorScheme.primaryContainer,
                            border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { levelMenuExpanded = true }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = selectedLevel.displayName,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = "▾",
                                    fontSize = 12.sp,
                                    color = colorScheme.onPrimaryContainer
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = levelMenuExpanded,
                            onDismissRequest = { levelMenuExpanded = false }
                        ) {
                            JlptLevel.entries.forEach { lvl ->
                                val supported = mindmapRepository.supportsLevel(lvl)
                                val count = availableCounts[lvl] ?: when (lvl) {
                                    JlptLevel.N5 -> 145
                                    JlptLevel.N4 -> 172
                                    else -> 0
                                }
                                DropdownMenuItem(
                                    enabled = supported,
                                    onClick = {
                                        levelMenuExpanded = false
                                        onSelectLevel(lvl)
                                    },
                                    text = {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = if (supported) {
                                                    "${lvl.displayName} ($count kanji)"
                                                } else {
                                                    "${lvl.displayName} (Soon)"
                                                },
                                                fontWeight = if (lvl == selectedLevel) FontWeight.Bold else FontWeight.Normal,
                                                color = when {
                                                    lvl == selectedLevel -> colorScheme.primary
                                                    supported -> colorScheme.onSurface
                                                    else -> colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                                }
                                            )
                                            if (lvl == selectedLevel) {
                                                Spacer(modifier = Modifier.width(12.dp))
                                                Text("✓", color = colorScheme.primary, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val currentData = levelData
            val currentLayout = layoutResult

            if (currentData != null && currentLayout != null) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds()
                        .onSizeChanged { viewportSize = it }
                ) {
                    MindmapCanvas2D(
                        data = currentData,
                        layout = currentLayout,
                        highlightedId = highlightedId,
                        pan = pan,
                        zoom = zoom,
                        isDark = isDark,
                        viewportSize = viewportSize,
                        onTransform = { nextPan, nextZoom ->
                            cameraAnimJob?.cancel()
                            pan = nextPan
                            zoom = nextZoom
                        },
                        onSelectNode = { nodeId ->
                            highlightedId = nodeId
                            popupNodeId = nodeId
                        },
                        onDoubleTapNode = { nodeId ->
                            if (zoom >= 1.35f) {
                                val (fitPan, fitZoom) = computeFitCamera(currentLayout)
                                animateCameraTo(fitPan, fitZoom)
                            } else {
                                centerNodeInViewport(nodeId, currentLayout, targetZoom = 1.50f, animate = true)
                            }
                        },
                        onDoubleTapBackground = {
                            val (fitPan, fitZoom) = computeFitCamera(currentLayout)
                            animateCameraTo(fitPan, fitZoom)
                        },
                        onClearSelection = {
                            highlightedId = null
                        }
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        isLoading -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(color = colorScheme.primary)
                                Text(
                                    text = "Building ${selectedLevel.displayName} mind map…",
                                    color = colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }

                        loadError != null -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Could not load ${selectedLevel.displayName} mind map",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colorScheme.onSurface
                                )
                                Text(
                                    text = loadError.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }

                        else -> {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = colorScheme.surface,
                                border = BorderStroke(1.dp, colorScheme.outline),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.padding(24.dp)
                                ) {
                                    Text(
                                        text = "${selectedLevel.displayName} Mind Map Coming Soon",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colorScheme.onSurface
                                    )
                                    Text(
                                        text = "Mind maps are currently ready for N5 and N4. Use the level menu above to explore them without changing your study deck.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        OutlinedButton(onClick = { onSelectLevel(JlptLevel.N5) }) {
                                            Text("Open N5")
                                        }
                                        Button(onClick = { onSelectLevel(JlptLevel.N4) }) {
                                            Text("Open N4")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Detail Popup (in-map navigation + animated strokes, zero external tab redirects)
    val activePopupId = popupNodeId
    val currentData = levelData
    val activeTree = currentTree
    val currentLayout = layoutResult
    if (activePopupId != null && currentData != null && activeTree != null && currentLayout != null) {
        fun jumpInsideMindmap(targetId: String) {
            if (currentData.treeContains(activeTree, targetId)) {
                highlightedId = targetId
                popupNodeId = targetId
                centerNodeInViewport(targetId, currentLayout, targetZoom = max(zoom, 1.0f), animate = true)
            } else {
                val nextTreeIdx = currentData.firstTreeIndexContaining(targetId)
                if (nextTreeIdx >= 0) {
                    onSelectTreeIndex(nextTreeIdx)
                    highlightedId = targetId
                    popupNodeId = targetId
                    val nextLayout = MindmapLayoutEngine.layoutTree(currentData.trees[nextTreeIdx])
                    centerNodeInViewport(targetId, nextLayout, targetZoom = 1.0f, animate = false)
                    centeredTreeKey = nextTreeIdx to viewportSize
                }
            }
        }

        val node = currentData.nodes[activePopupId]
        val base = currentData.bases[activePopupId]
        when {
            node != null -> KanjiDetailPopup(
                node = node,
                data = currentData,
                isDark = isDark,
                strokeRepository = strokeRepository,
                onSelectInMap = ::jumpInsideMindmap,
                onDismiss = { popupNodeId = null }
            )
            base != null -> BaseDetailPopup(
                base = base,
                data = currentData,
                onSelectKanji = ::jumpInsideMindmap,
                onDismiss = { popupNodeId = null }
            )
        }
    }
}

@Composable
private fun MindmapCanvas2D(
    data: MindmapLevelData,
    layout: MindmapLayoutResult,
    highlightedId: String?,
    pan: Offset,
    zoom: Float,
    isDark: Boolean,
    viewportSize: IntSize,
    onTransform: (Offset, Float) -> Unit,
    onSelectNode: (String) -> Unit,
    onDoubleTapNode: (String) -> Unit,
    onDoubleTapBackground: () -> Unit,
    onClearSelection: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current.density

    val latestPan by rememberUpdatedState(pan)
    val latestZoom by rememberUpdatedState(zoom)
    val latestLayout by rememberUpdatedState(layout)
    val latestViewport by rememberUpdatedState(viewportSize)
    val latestOnTransform by rememberUpdatedState(onTransform)
    val latestOnSelectNode by rememberUpdatedState(onSelectNode)
    val latestOnDoubleTapNode by rememberUpdatedState(onDoubleTapNode)
    val latestOnDoubleTapBackground by rememberUpdatedState(onDoubleTapBackground)
    val latestOnClearSelection by rememberUpdatedState(onClearSelection)

    val depthColors = remember(colorScheme.primary, isDark) {
        if (isDark) {
            listOf(
                colorScheme.primary,
                Color(0xFFFB923C),
                Color(0xFF60A5FA),
                Color(0xFFA78BFA),
                Color(0xFF4ADE80)
            )
        } else {
            listOf(
                colorScheme.primary,
                Color(0xFFC2410C),
                Color(0xFF1D4ED8),
                Color(0xFF6D28D9),
                Color(0xFF15803D)
            )
        }
    }

    val baseFillColor = if (isDark) Color(0xFF0E141D) else colorScheme.surfaceVariant
    val baseBorderColor = if (isDark) Color(0xFF2B4860) else Color(0xFF3B6E8C)
    val baseGlyphColor = if (isDark) Color(0xFF7DD3FC) else Color(0xFF0369A1)
    val crossRelColor = if (isDark) Color(0xFF60A5FA) else Color(0xFF2563EB)
    val antonymArcColor = if (isDark) Color(0xFFF472B6) else Color(0xFFDB2777)
    val sharedCompArcColor = if (isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)

    // Pre-compute visible subtle component arcs + active selection cross-arcs within this single tree
    val arcsInfo = remember(data, layout, highlightedId) {
        val treePairs = layout.treeEdges.mapTo(HashSet()) {
            if (it.fromId < it.toId) it.fromId to it.toId else it.toId to it.fromId
        }
        val focusSet = HashSet<String>()
        val activeCrossArcs = mutableListOf<MindmapEdge>()
        val subtleComponentArcs = mutableListOf<MindmapEdge>()

        val sel = highlightedId?.takeIf { it in layout.nodes }
        if (sel != null) {
            if (sel in data.bases) {
                focusSet.addAll(layout.nodes.keys)
            } else {
                focusSet.add(sel)
                for (edge in data.edgesById[sel].orEmpty()) {
                    val other = if (edge.sourceId == sel) edge.targetId else edge.sourceId
                    if (other in layout.nodes) {
                        focusSet.add(other)
                        val pair = if (edge.sourceId < edge.targetId) {
                            edge.sourceId to edge.targetId
                        } else {
                            edge.targetId to edge.sourceId
                        }
                        if (pair !in treePairs) {
                            activeCrossArcs.add(edge)
                        }
                    }
                }
            }
        } else {
            val seen = HashSet<Pair<String, String>>()
            for (nodeId in layout.nodes.keys) {
                if (nodeId in data.bases) continue
                for (edge in data.edgesById[nodeId].orEmpty()) {
                    if (edge.type != MindmapRepository.TYPE_SHARED_COMPONENT) continue
                    val other = if (edge.sourceId == nodeId) edge.targetId else edge.sourceId
                    if (other !in layout.nodes) continue
                    val pair = if (nodeId < other) nodeId to other else other to nodeId
                    if (pair !in treePairs && seen.add(pair)) {
                        subtleComponentArcs.add(edge)
                    }
                }
            }
        }
        Triple(focusSet, activeCrossArcs.take(14), subtleComponentArcs.take(8))
    }

    val kanjiPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT
        }
    }
    val labelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
        }
    }
    val dashEffect = remember(density) {
        PathEffect.dashPathEffect(floatArrayOf(3f * density, 2.5f * density), 0f)
    }
    val arcDashEffect = remember(density) {
        PathEffect.dashPathEffect(floatArrayOf(5f * density, 3.5f * density), 0f)
    }
    val crossPath = remember { Path() }

    fun hitNodeAt(tapOffset: Offset): String? {
        val worldX = (tapOffset.x - latestPan.x) / (latestZoom * density)
        val worldY = (tapOffset.y - latestPan.y) / (latestZoom * density)
        val pad = 8f
        return latestLayout.nodes.values.firstOrNull { node ->
            worldX in (node.left - pad)..(node.right + pad) &&
                worldY in (node.top - pad)..(node.bottom + pad)
        }?.id
    }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTransformGestures { centroid, panChange, zoomChange, _ ->
                    val curZoom = latestZoom
                    val curPan = latestPan
                    val nextZoom = (curZoom * zoomChange).coerceIn(MIN_ZOOM, MAX_ZOOM)
                    val worldFocal = (centroid - curPan) / curZoom
                    var nextPan = centroid - worldFocal * nextZoom + panChange

                    val vp = latestViewport
                    if (vp.width > 0 && vp.height > 0) {
                        val contentW = latestLayout.worldWidth * density * nextZoom
                        val contentH = latestLayout.worldHeight * density * nextZoom
                        val minX = -contentW + vp.width * 0.20f
                        val maxX = vp.width * 0.80f
                        val minY = -contentH + vp.height * 0.20f
                        val maxY = vp.height * 0.80f
                        nextPan = Offset(
                            x = nextPan.x.coerceIn(min(minX, maxX), max(minX, maxX)),
                            y = nextPan.y.coerceIn(min(minY, maxY), max(minY, maxY))
                        )
                    }
                    latestOnTransform(nextPan, nextZoom)
                }
            }
            .pointerInput(density) {
                detectTapGestures(
                    onTap = { tapOffset ->
                        val hit = hitNodeAt(tapOffset)
                        if (hit != null) {
                            latestOnSelectNode(hit)
                        } else {
                            latestOnClearSelection()
                        }
                    },
                    onDoubleTap = { tapOffset ->
                        val hit = hitNodeAt(tapOffset)
                        if (hit != null) {
                            latestOnDoubleTapNode(hit)
                        } else {
                            latestOnDoubleTapBackground()
                        }
                    }
                )
            }
    ) {
        val (focusSet, activeCrossArcs, subtleComponentArcs) = arcsInfo
        val baseSelected = highlightedId != null && highlightedId in data.bases
        val showLabelsAndGuides = zoom >= LOD_LABEL_MIN_ZOOM

        withTransform({
            translate(pan.x, pan.y)
            scale(zoom, zoom, Offset.Zero)
        }) {
            // 1. Straight tree connector lines
            for (te in layout.treeEdges) {
                val isActive = highlightedId != null && (
                    te.fromId == highlightedId ||
                        te.toId == highlightedId ||
                        baseSelected
                    )
                val alpha = if (highlightedId == null || isActive) 1f else 0.28f
                val lineColor = when {
                    isActive && baseSelected -> baseGlyphColor
                    isActive -> colorScheme.primary
                    else -> colorScheme.outline
                }.copy(alpha = alpha)

                drawLine(
                    color = lineColor,
                    start = Offset(te.x1 * density, te.y1 * density),
                    end = Offset(te.x2 * density, te.y2 * density),
                    strokeWidth = (if (isActive) 2.1f else 1.2f) * density
                )
            }

            // 2. Subtle component-builder arcs (when idle) or bright cross-links (when focused)
            val arcsToDraw = if (highlightedId == null) subtleComponentArcs else activeCrossArcs
            for (arc in arcsToDraw) {
                val a = layout.nodes[arc.sourceId] ?: continue
                val b = layout.nodes[arc.targetId] ?: continue
                val ax = a.x * density
                val ay = a.y * density
                val bx = b.x * density
                val by = b.y * density
                val horizontalDist = abs(a.x - b.x)
                val mx = (ax + bx) / 2f + if (horizontalDist < 40f) 44f * density else 0f
                val my = (ay + by) / 2f - if (horizontalDist >= 40f) 32f * density else 0f

                val baseColor = when (arc.type) {
                    MindmapRepository.TYPE_ANTONYM -> antonymArcColor
                    MindmapRepository.TYPE_SHARED_COMPONENT -> sharedCompArcColor
                    else -> colorScheme.primary
                }
                val arcAlpha = if (highlightedId == null) 0.22f else 0.70f

                crossPath.reset()
                crossPath.moveTo(ax, ay)
                crossPath.quadraticTo(mx, my, bx, by)
                drawPath(
                    path = crossPath,
                    color = baseColor.copy(alpha = arcAlpha),
                    style = Stroke(
                        width = (if (highlightedId == null) 1.1f else 1.5f) * density,
                        pathEffect = arcDashEffect
                    )
                )
            }

            // 3. Base badges & Kanji square tiles
            for (placed in layout.nodes.values) {
                val isSel = placed.id == highlightedId
                val isRel = highlightedId != null && placed.id in focusSet && !isSel
                val dimAlpha = if (highlightedId != null && !isSel && !isRel) 0.30f else 1f

                val cx = placed.x * density
                val cy = placed.y * density
                val w = placed.width * density
                val h = placed.height * density
                val left = placed.left * density
                val top = placed.top * density

                if (placed.isBase) {
                    val base = data.bases[placed.id] ?: continue

                    if (showLabelsAndGuides) {
                        drawIntoCanvas { canvas ->
                            labelPaint.color = (if (isSel) baseGlyphColor else colorScheme.onSurfaceVariant)
                                .copy(alpha = dimAlpha)
                                .toArgb()
                            labelPaint.textSize = 11f * density
                            labelPaint.typeface = if (isSel) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                            canvas.nativeCanvas.drawText(base.label, cx, top - 7f * density, labelPaint)
                        }
                    }

                    val radius = 9f * density
                    drawRoundRect(
                        color = baseFillColor.copy(alpha = dimAlpha),
                        topLeft = Offset(left, top),
                        size = Size(w, h),
                        cornerRadius = CornerRadius(radius, radius)
                    )
                    drawRoundRect(
                        color = (if (isSel || isRel) baseGlyphColor else baseBorderColor)
                            .copy(alpha = dimAlpha),
                        topLeft = Offset(left, top),
                        size = Size(w, h),
                        cornerRadius = CornerRadius(radius, radius),
                        style = Stroke(
                            width = (if (isSel) 1.9f else 1.2f) * density,
                            pathEffect = dashEffect
                        )
                    )

                    drawIntoCanvas { canvas ->
                        kanjiPaint.color = baseGlyphColor.copy(alpha = dimAlpha).toArgb()
                        kanjiPaint.textSize = 14f * density
                        kanjiPaint.typeface = Typeface.DEFAULT_BOLD
                        canvas.nativeCanvas.drawText(base.glyph, cx, cy + 5f * density, kanjiPaint)
                    }
                } else {
                    val kanji = data.nodes[placed.id] ?: continue
                    val glyphColor = depthColors[min(placed.colorDepth, depthColors.lastIndex)]
                    val tileBg = if (isSel) {
                        if (isDark) Color(0xFF1D1A15) else colorScheme.primaryContainer
                    } else {
                        colorScheme.surface
                    }
                    val tileStroke = when {
                        isSel -> colorScheme.primary
                        isRel -> crossRelColor
                        else -> colorScheme.outline
                    }

                    if (showLabelsAndGuides) {
                        drawIntoCanvas { canvas ->
                            labelPaint.color = (if (isSel) colorScheme.onSurface else colorScheme.onSurfaceVariant)
                                .copy(alpha = dimAlpha)
                                .toArgb()
                            labelPaint.textSize = 11f * density
                            labelPaint.typeface = if (isSel) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                            canvas.nativeCanvas.drawText(kanji.label, cx, top - 7f * density, labelPaint)
                        }
                    }

                    val radius = 5f * density
                    drawRoundRect(
                        color = tileBg.copy(alpha = dimAlpha),
                        topLeft = Offset(left, top),
                        size = Size(w, h),
                        cornerRadius = CornerRadius(radius, radius)
                    )
                    drawRoundRect(
                        color = tileStroke.copy(alpha = dimAlpha),
                        topLeft = Offset(left, top),
                        size = Size(w, h),
                        cornerRadius = CornerRadius(radius, radius),
                        style = Stroke(width = (if (isSel) 2.1f else if (isRel) 1.5f else 1.0f) * density)
                    )

                    if (showLabelsAndGuides) {
                        val guideColor = colorScheme.outlineVariant.copy(alpha = dimAlpha * 0.85f)
                        val inset = 4f * density
                        drawLine(
                            color = guideColor,
                            start = Offset(left + inset, cy),
                            end = Offset(left + w - inset, cy),
                            strokeWidth = 0.7f * density,
                            pathEffect = dashEffect
                        )
                        drawLine(
                            color = guideColor,
                            start = Offset(cx, top + inset),
                            end = Offset(cx, top + h - inset),
                            strokeWidth = 0.7f * density,
                            pathEffect = dashEffect
                        )
                    }

                    drawIntoCanvas { canvas ->
                        kanjiPaint.color = glyphColor.copy(alpha = dimAlpha).toArgb()
                        kanjiPaint.textSize = 24f * density
                        kanjiPaint.typeface = Typeface.DEFAULT
                        canvas.nativeCanvas.drawText(kanji.character, cx, cy + 8.5f * density, kanjiPaint)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KanjiDetailPopup(
    node: HydratedMindmapNode,
    data: MindmapLevelData,
    isDark: Boolean,
    strokeRepository: StrokeRepository,
    onSelectInMap: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    var strokeData by remember(node.character) {
        mutableStateOf(strokeRepository.cachedStrokesFor(node.character))
    }
    var replayTrigger by remember(node.character) { mutableIntStateOf(0) }

    LaunchedEffect(node.character) {
        if (strokeData.isEmpty()) {
            strokeData = strokeRepository.strokesFor(node.character)
        }
    }

    val relSeen = LinkedHashSet<String>()
    val relatedList = mutableListOf<Pair<String, String>>()
    for (r in node.related) {
        if (r.id in data.nodes && relSeen.add(r.id)) {
            relatedList.add(r.id to r.label)
        }
    }
    for (edge in data.edgesById[node.id].orEmpty()) {
        val other = if (edge.sourceId == node.id) edge.targetId else edge.sourceId
        if (edge.type != MindmapRepository.TYPE_COMPOUND && other in data.nodes && relSeen.add(other)) {
            relatedList.add(other to edge.label)
        }
    }

    val compoundWords = node.compounds.mapTo(HashSet()) { it.word }
    val standaloneVocab = node.vocabulary.filter { it.word !in compoundWords }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colorScheme.surface,
            border = BorderStroke(1.dp, colorScheme.outline),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 24.dp)
                .heightIn(max = 660.dp)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header with live animated stroke box (tap to replay)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (isDark) Color(0xFF070709) else colorScheme.surfaceVariant,
                                border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .size(92.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable(enabled = strokeData.isNotEmpty()) {
                                        replayTrigger++
                                    }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (strokeData.isNotEmpty()) {
                                        AnimatedKanjiStrokes(
                                            character = node.character,
                                            strokeData = strokeData,
                                            modifier = Modifier.fillMaxSize(),
                                            strokeColor = colorScheme.onSurface,
                                            guideColor = colorScheme.outlineVariant,
                                            numberColor = colorScheme.primary,
                                            animate = true,
                                            loop = true,
                                            replayTrigger = replayTrigger,
                                            showStrokeNumbers = true
                                        )
                                    } else {
                                        Text(
                                            text = node.character,
                                            fontSize = 42.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = colorScheme.primary
                                        )
                                    }
                                }
                            }
                            if (strokeData.isNotEmpty()) {
                                Text(
                                    text = "Tap to replay",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colorScheme.onSurfaceVariant,
                                    fontSize = 10.sp
                                )
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = node.meanings.joinToString(", "),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.onSurface
                            )
                            Text(
                                text = "On: ${node.onyomi.joinToString("・").ifEmpty { "—" }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Kun: ${node.kunyomi.joinToString("・").ifEmpty { "—" }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${node.strokeCount} strokes · ${node.jlpt.displayName}",
                                style = MaterialTheme.typography.labelSmall,
                                color = colorScheme.primary
                            )
                        }
                    }

                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close popup",
                            tint = colorScheme.onSurfaceVariant
                        )
                    }
                }

                HorizontalDivider(color = colorScheme.outlineVariant)

                Text(
                    text = node.contextual,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurface
                )

                // Radical & Components
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionCaption("RADICAL & COMPONENTS")
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, colorScheme.outline)
                        ) {
                            Text(
                                text = "${node.radical.glyph}  ${node.radical.meaning}",
                                style = MaterialTheme.typography.labelMedium,
                                color = colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            )
                        }
                        node.components.forEach { comp ->
                            val linked = comp.linkedId?.takeIf { it in data.nodes }
                            when {
                                linked != null -> Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = colorScheme.primaryContainer,
                                    border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onSelectInMap(linked) }
                                ) {
                                    Text(
                                        text = "${comp.glyph} (${comp.name}) ↗",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                    )
                                }

                                comp.baseId != null -> Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = colorScheme.surfaceVariant.copy(alpha = 0.75f),
                                    border = BorderStroke(1.dp, colorScheme.outlineVariant)
                                ) {
                                    val baseNote = comp.baseKanjiChar?.let { "$it · N5 base" } ?: "N5 base"
                                    Text(
                                        text = "${comp.glyph} (${comp.name} · $baseNote)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                    )
                                }

                                else -> Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = colorScheme.surfaceVariant,
                                    border = BorderStroke(1.dp, colorScheme.outlineVariant)
                                ) {
                                    Text(
                                        text = "${comp.glyph}  ${comp.name}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Related Kanji (clickable within level — auto-switches radical if needed)
                if (relatedList.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionCaption("RELATED KANJI (${relatedList.size})")
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            relatedList.forEach { (targetId, _) ->
                                val target = data.nodes[targetId] ?: return@forEach
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = colorScheme.surfaceVariant,
                                    border = BorderStroke(1.dp, colorScheme.outline),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onSelectInMap(targetId) }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                    ) {
                                        Text(
                                            text = target.character,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.sp,
                                            color = colorScheme.primary
                                        )
                                        Text(
                                            text = target.label,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Combinations & Vocabulary
                if (node.compounds.isNotEmpty() || standaloneVocab.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionCaption("COMBINATIONS & VOCABULARY")
                        node.compounds.take(6).forEach { comp ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                border = BorderStroke(1.dp, colorScheme.outlineVariant)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${comp.word}  (${comp.reading})",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colorScheme.onSurface
                                        )
                                        Text(
                                            text = comp.meaning,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        comp.partnerIds.forEach { pid ->
                                            val partner = data.nodes[pid] ?: return@forEach
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = colorScheme.surface,
                                                border = BorderStroke(1.dp, colorScheme.outline),
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .clickable { onSelectInMap(pid) }
                                            ) {
                                                Text(
                                                    text = partner.character,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = colorScheme.primary,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        standaloneVocab.take(4).forEach { ex ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                border = BorderStroke(1.dp, colorScheme.outlineVariant)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${ex.word}  (${ex.reading})",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            color = colorScheme.onSurface
                                        )
                                        Text(
                                            text = ex.meaning,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Memory Association
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = "Memory Association",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.primary
                        )
                        Text(
                            text = node.associations.mnemonic,
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurface
                        )
                        Text(
                            text = node.associations.visual,
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BaseDetailPopup(
    base: MindmapBase,
    data: MindmapLevelData,
    onSelectKanji: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    val memberIds = remember(base.id, data.trees) {
        val root = data.trees.firstOrNull { it.id == base.id }
        if (root != null) {
            data.collectKanjiIds(root)
        } else {
            emptyList()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = colorScheme.surface,
            border = BorderStroke(1.dp, colorScheme.outline),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp)
                .heightIn(max = 520.dp)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, colorScheme.outline)
                        ) {
                            Text(
                                text = base.glyph,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = base.label,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colorScheme.onSurface
                            )
                            Text(
                                text = base.name,
                                style = MaterialTheme.typography.bodySmall,
                                color = colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close popup",
                            tint = colorScheme.onSurfaceVariant
                        )
                    }
                }

                Text(
                    text = base.meaning,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurface
                )

                if (base.baseId != null) {
                    val baseDisplay = base.baseKanjiChar?.let { "$it (${base.baseId})" } ?: base.baseId
                    Text(
                        text = "Uses N5 base $baseDisplay as a structural radical anchor only.",
                        style = MaterialTheme.typography.labelSmall,
                        color = colorScheme.onSurfaceVariant
                    )
                }

                if (memberIds.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionCaption("${data.level.displayName} KANJI IN BRANCH (${memberIds.size})")
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            memberIds.forEach { kid ->
                                val k = data.nodes[kid] ?: return@forEach
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = colorScheme.surfaceVariant,
                                    border = BorderStroke(1.dp, colorScheme.outline),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onSelectKanji(kid) }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                    ) {
                                        Text(
                                            text = k.character,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.sp,
                                            color = colorScheme.primary
                                        )
                                        Text(
                                            text = k.label,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionCaption(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.6.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
