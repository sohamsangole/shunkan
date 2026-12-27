package com.shunkan.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shunkan.app.data.ActiveSetState
import com.shunkan.app.data.AppAccentColor
import com.shunkan.app.data.ShunkanRepository
import com.shunkan.app.data.StrokeRepository
import com.shunkan.app.data.local.KanjiDatabase
import com.shunkan.app.data.local.entities.KanjiEntity
import com.shunkan.app.data.mindmap.MindmapRepository
import com.shunkan.app.domain.JlptLevel
import com.shunkan.app.domain.KanjiSelector
import com.shunkan.app.domain.KanjiSet
import com.shunkan.app.ui.home.HomeScreen
import com.shunkan.app.ui.mindmap.MindmapScreen
import com.shunkan.app.ui.onboarding.OnboardingScreen
import com.shunkan.app.ui.practice.StrokePracticeScreen
import com.shunkan.app.ui.quiz.ReadingQuizScreen
import com.shunkan.app.ui.settings.SettingsScreen
import com.shunkan.app.ui.theme.ShunkanTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class MainTab(val label: String) {
    HOME("Flashcard"),
    PRACTICE("Strokes"),
    MINDMAP("Mindmap"),
    READING("Reading"),
    SETTINGS("Settings")
}

private val MindmapNavIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "Mindmap",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.9f
        ) {
            moveTo(6.8f, 12f)
            lineTo(14.5f, 6.4f)
            moveTo(6.8f, 12f)
            lineTo(14.5f, 12f)
            moveTo(6.8f, 12f)
            lineTo(14.5f, 17.6f)
        }
        path(fill = SolidColor(Color.Black)) {
            moveTo(3f, 9.5f)
            lineTo(7.5f, 9.5f)
            lineTo(7.5f, 14.5f)
            lineTo(3f, 14.5f)
            close()
        }
        path(fill = SolidColor(Color.Black)) {
            moveTo(14.5f, 4.2f)
            lineTo(20.5f, 4.2f)
            lineTo(20.5f, 8.2f)
            lineTo(14.5f, 8.2f)
            close()
            moveTo(14.5f, 10f)
            lineTo(20.5f, 10f)
            lineTo(20.5f, 14f)
            lineTo(14.5f, 14f)
            close()
            moveTo(14.5f, 15.8f)
            lineTo(20.5f, 15.8f)
            lineTo(20.5f, 19.8f)
            lineTo(14.5f, 19.8f)
            close()
        }
    }.build()
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as? ShunkanApplication
        val repository = ShunkanRepository.from(this)
        val strokeRepository = app?.strokeRepository ?: StrokeRepository(this)
        val mindmapRepository = app?.mindmapRepository ?: MindmapRepository(this)
        val quizSelector = KanjiSelector(
            dao = app?.database?.kanjiDao()
                ?: KanjiDatabase.getInstance(this).kanjiDao(),
            prefs = repository.userPrefs
        )

        setContent {
            val prefsState by repository.prefsFlow.collectAsState(initial = null)
            val prefs = prefsState
            val scope = rememberCoroutineScope()
            var selectedTab by rememberSaveable { mutableStateOf(MainTab.HOME) }
            var activeSetState by remember { mutableStateOf<ActiveSetState?>(null) }
            var setsByLevel by remember { mutableStateOf<Map<JlptLevel, List<KanjiSet>>>(emptyMap()) }
            var difficultStrokes by remember { mutableStateOf<List<String>>(emptyList()) }
            var easyStrokes by remember { mutableStateOf<List<String>>(emptyList()) }
            var practiceKanji by remember { mutableStateOf<KanjiEntity?>(null) }
            var practiceStrokes by remember { mutableStateOf<List<String>>(emptyList()) }
            var readingKanji by remember { mutableStateOf<KanjiEntity?>(null) }
            var availableCounts by remember { mutableStateOf<Map<JlptLevel, Int>>(emptyMap()) }
            var isSeeding by remember { mutableStateOf(false) }
            var seedError by remember { mutableStateOf<String?>(null) }
            var retryTrigger by remember { mutableIntStateOf(0) }

            LaunchedEffect(prefs?.isSeeded, retryTrigger) {
                val activePrefs = prefs ?: return@LaunchedEffect
                if (activePrefs.isSeeded && availableCounts.isEmpty()) {
                    availableCounts = withContext(Dispatchers.IO) {
                        runCatching { repository.availableLevelCounts() }.getOrDefault(emptyMap())
                    }
                }
            }

            LaunchedEffect(
                prefs?.activeSetId,
                prefs?.activePairIndex,
                prefs?.currentKanjiId,
                prefs?.isSeeded,
                prefs?.levelWeights,
                retryTrigger
            ) {
                val activePrefs = prefs ?: return@LaunchedEffect
                isSeeding = !activePrefs.isSeeded
                seedError = null

                val activeLevels = activePrefs.levelWeights
                    .filterValues { it > 0 }
                    .keys
                    .ifEmpty { activePrefs.levelWeights.keys }
                    .sortedBy { it.ordinal }

                val loaded = withContext(Dispatchers.IO) {
                    runCatching {
                        if (availableCounts.isEmpty()) {
                            val counts = repository.availableLevelCounts()
                            withContext(Dispatchers.Main) { availableCounts = counts }
                        }
                        val grouped = repository.setsForSelectedLevels(activeLevels)
                        val state = repository.ensureActiveSetState(activeLevels)
                        val diffStrokes = state?.let { strokeRepository.strokesFor(it.pair.difficult.character) }.orEmpty()
                        val easyStr = state?.let { strokeRepository.strokesFor(it.pair.easy.character) }.orEmpty()
                        Triple(grouped, state, diffStrokes to easyStr)
                    }.onFailure {
                        seedError = it.message ?: "Unknown seeding error"
                    }.getOrNull()
                }

                setsByLevel = loaded?.first.orEmpty()
                activeSetState = loaded?.second
                difficultStrokes = loaded?.third?.first.orEmpty()
                easyStrokes = loaded?.third?.second.orEmpty()

                val activeDifficult = loaded?.second?.pair?.difficult
                val pKanji = practiceKanji
                if ((pKanji == null || JlptLevel.fromString(pKanji.jlpt) !in activeLevels) && activeDifficult != null) {
                    practiceKanji = activeDifficult
                    practiceStrokes = loaded.third.first
                }
                val rKanji = readingKanji
                if ((rKanji == null || JlptLevel.fromString(rKanji.jlpt) !in activeLevels) && activeDifficult != null) {
                    readingKanji = activeDifficult
                }
                isSeeding = false
            }

            ShunkanTheme(
                darkTheme = prefs?.darkMode ?: true,
                accentColor = prefs?.primaryColor ?: AppAccentColor.SAGE
            ) {
                when {
                    prefs == null -> {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            Box(modifier = Modifier.fillMaxSize())
                        }
                    }

                    !prefs.hasCompletedOnboarding -> {
                        OnboardingScreen(
                            levelWeights = prefs.levelWeights,
                            availableCounts = availableCounts,
                            onLevelWeightsChange = { updatedWeights ->
                                scope.launch(Dispatchers.IO) {
                                    repository.userPrefs.setLevelWeights(updatedWeights)
                                    repository.ensureActiveSetState()
                                }
                            },
                            onComplete = {
                                scope.launch(Dispatchers.IO) {
                                    repository.userPrefs.setHasCompletedOnboarding(true)
                                    repository.ensureActiveSetState()
                                }
                            }
                        )
                    }

                    else -> {
                        var mindmapLevel by rememberSaveable(prefs.jlptLevel) {
                            mutableStateOf(prefs.jlptLevel)
                        }
                        var mindmapTreeIndex by rememberSaveable(mindmapLevel) {
                            mutableIntStateOf(0)
                        }
                        Scaffold(
                            contentWindowInsets = WindowInsets(0, 0, 0, 0),
                            bottomBar = {
                                NavigationBar(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    tonalElevation = 0.dp
                                ) {
                                    val navColors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    NavigationBarItem(
                                        selected = selectedTab == MainTab.HOME,
                                        onClick = { selectedTab = MainTab.HOME },
                                        colors = navColors,
                                        icon = { Icon(Icons.Default.Home, contentDescription = "Flashcard") },
                                        label = { Text(MainTab.HOME.label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                                    )
                                    NavigationBarItem(
                                        selected = selectedTab == MainTab.PRACTICE,
                                        onClick = {
                                            if (practiceKanji == null && activeSetState != null) {
                                                practiceKanji = activeSetState!!.pair.difficult
                                                practiceStrokes = difficultStrokes
                                            }
                                            selectedTab = MainTab.PRACTICE
                                        },
                                        colors = navColors,
                                        icon = { Icon(Icons.Default.Edit, contentDescription = "Strokes") },
                                        label = { Text(MainTab.PRACTICE.label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                                    )
                                    NavigationBarItem(
                                        selected = selectedTab == MainTab.MINDMAP,
                                        onClick = { selectedTab = MainTab.MINDMAP },
                                        colors = navColors,
                                        icon = { Icon(MindmapNavIcon, contentDescription = "Mindmap") },
                                        label = { Text(MainTab.MINDMAP.label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                                    )
                                    NavigationBarItem(
                                        selected = selectedTab == MainTab.READING,
                                        onClick = {
                                            if (readingKanji == null && activeSetState != null) {
                                                readingKanji = activeSetState!!.pair.difficult
                                            }
                                            selectedTab = MainTab.READING
                                        },
                                        colors = navColors,
                                        icon = { Icon(Icons.Default.CheckCircle, contentDescription = "Reading") },
                                        label = { Text(MainTab.READING.label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                                    )
                                    NavigationBarItem(
                                        selected = selectedTab == MainTab.SETTINGS,
                                        onClick = { selectedTab = MainTab.SETTINGS },
                                        colors = navColors,
                                        icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                                        label = { Text(MainTab.SETTINGS.label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
                                    )
                                }
                            }
                        ) { navPadding ->
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(bottom = navPadding.calculateBottomPadding())
                                    .consumeWindowInsets(navPadding)
                                    .imePadding()
                            ) {
                                when (selectedTab) {
                                    MainTab.HOME -> HomeScreen(
                                        prefs = prefs,
                                        activeSetState = activeSetState,
                                        difficultStrokes = difficultStrokes,
                                        easyStrokes = easyStrokes,
                                        setsByLevel = setsByLevel,
                                        isSeeding = isSeeding,
                                        seedError = seedError,
                                        onSelectSet = { setId ->
                                            scope.launch(Dispatchers.IO) {
                                                repository.selectSet(setId)
                                            }
                                        },
                                        onOpenPractice = { targetKanji ->
                                            val strokes = if (targetKanji.id == activeSetState?.pair?.easy?.id) {
                                                easyStrokes
                                            } else {
                                                difficultStrokes
                                            }
                                            practiceKanji = targetKanji
                                            practiceStrokes = strokes
                                            selectedTab = MainTab.PRACTICE
                                        },
                                        onRetrySeed = { retryTrigger++ }
                                    )

                                    MainTab.PRACTICE -> StrokePracticeScreen(
                                        kanji = practiceKanji ?: activeSetState?.pair?.difficult,
                                        strokeData = if (practiceKanji != null) practiceStrokes else difficultStrokes,
                                        streak = prefs.practiceStreak,
                                        onStreakChange = { updatedStreak ->
                                            scope.launch(Dispatchers.IO) {
                                                repository.userPrefs.setPracticeStreak(updatedStreak)
                                            }
                                        },
                                        onPickNextPracticeKanji = {
                                            scope.launch(Dispatchers.IO) {
                                                val next = quizSelector.pickNext()?.kanji ?: return@launch
                                                val strokes = strokeRepository.strokesFor(next.character)
                                                withContext(Dispatchers.Main) {
                                                    practiceKanji = next
                                                    practiceStrokes = strokes
                                                }
                                            }
                                        }
                                    )

                                    MainTab.MINDMAP -> MindmapScreen(
                                        selectedLevel = mindmapLevel,
                                        selectedTreeIndex = mindmapTreeIndex,
                                        onSelectLevel = { mindmapLevel = it },
                                        onSelectTreeIndex = { mindmapTreeIndex = it },
                                        availableCounts = availableCounts,
                                        repository = repository,
                                        mindmapRepository = mindmapRepository,
                                        strokeRepository = strokeRepository
                                    )

                                    MainTab.READING -> ReadingQuizScreen(
                                        kanji = readingKanji ?: activeSetState?.pair?.difficult,
                                        streak = prefs.readingStreak,
                                        onStreakChange = { updatedStreak ->
                                            scope.launch(Dispatchers.IO) {
                                                repository.userPrefs.setReadingStreak(updatedStreak)
                                            }
                                        },
                                        onNextKanji = {
                                            scope.launch(Dispatchers.IO) {
                                                val next = quizSelector.pickNext()?.kanji ?: return@launch
                                                withContext(Dispatchers.Main) {
                                                    readingKanji = next
                                                }
                                            }
                                        }
                                    )

                                    MainTab.SETTINGS -> SettingsScreen(
                                        prefs = prefs,
                                        availableCounts = availableCounts,
                                        onLevelWeightsChange = { updatedWeights ->
                                            scope.launch(Dispatchers.IO) {
                                                repository.userPrefs.setLevelWeights(updatedWeights)
                                            }
                                        },
                                        onRotationIntervalChange = { interval ->
                                            scope.launch(Dispatchers.IO) {
                                                repository.userPrefs.setRotationInterval(interval)
                                            }
                                        },
                                        onShowOnHomeScreenChange = { show ->
                                            scope.launch(Dispatchers.IO) {
                                                repository.userPrefs.setShowOnHomeScreen(show)
                                            }
                                        },
                                        onDarkModeChange = { dark ->
                                            scope.launch(Dispatchers.IO) {
                                                repository.userPrefs.setDarkMode(dark)
                                            }
                                        },
                                        onPrimaryColorChange = { color ->
                                            scope.launch(Dispatchers.IO) {
                                                repository.userPrefs.setPrimaryColor(color)
                                            }
                                        },
                                        onReopenOnboarding = {
                                            selectedTab = MainTab.HOME
                                            scope.launch(Dispatchers.IO) {
                                                repository.userPrefs.setHasCompletedOnboarding(false)
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            (application as? ShunkanApplication)?.onAppBackgrounded()
        }
    }
}
