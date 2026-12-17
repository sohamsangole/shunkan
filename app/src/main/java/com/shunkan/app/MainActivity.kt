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
import androidx.compose.ui.unit.dp
import com.shunkan.app.data.AppAccentColor
import com.shunkan.app.data.ShunkanRepository
import com.shunkan.app.data.StrokeRepository
import com.shunkan.app.data.local.KanjiDatabase
import com.shunkan.app.data.local.entities.KanjiEntity
import com.shunkan.app.data.local.entities.KanjiWithExamples
import com.shunkan.app.domain.KanjiSelector
import com.shunkan.app.ui.home.HomeScreen
import com.shunkan.app.ui.onboarding.OnboardingScreen
import com.shunkan.app.ui.practice.StrokePracticeScreen
import com.shunkan.app.ui.quiz.ReadingQuizScreen
import com.shunkan.app.ui.settings.SettingsScreen
import com.shunkan.app.ui.theme.ShunkanTheme
import com.shunkan.app.widget.ShunkanWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class MainTab(val label: String) {
    HOME("Flashcard"),
    PRACTICE("Strokes"),
    READING("Reading"),
    SETTINGS("Settings")
}

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as? ShunkanApplication
        val repository = ShunkanRepository.from(this)
        val strokeRepository = app?.strokeRepository ?: StrokeRepository(this)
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
            var currentKanji by remember { mutableStateOf<KanjiWithExamples?>(null) }
            var currentStrokes by remember { mutableStateOf<List<String>>(emptyList()) }
            var practiceKanji by remember { mutableStateOf<KanjiEntity?>(null) }
            var practiceStrokes by remember { mutableStateOf<List<String>>(emptyList()) }
            var readingKanji by remember { mutableStateOf<KanjiEntity?>(null) }
            var isSeeding by remember { mutableStateOf(false) }
            var seedError by remember { mutableStateOf<String?>(null) }
            var retryTrigger by remember { mutableIntStateOf(0) }

            LaunchedEffect(prefs?.currentKanjiId, prefs?.isSeeded, retryTrigger) {
                val activePrefs = prefs ?: return@LaunchedEffect
                isSeeding = !activePrefs.isSeeded
                seedError = null
                val loaded = withContext(Dispatchers.IO) {
                    runCatching {
                        val kanji = repository.ensureCurrentKanji()
                        val strokes = kanji?.let { strokeRepository.strokesFor(it.kanji.character) }.orEmpty()
                        kanji to strokes
                    }.onFailure {
                        seedError = it.message ?: "Unknown seeding error"
                    }.getOrNull()
                }
                currentKanji = loaded?.first
                currentStrokes = loaded?.second.orEmpty()
                if (practiceKanji == null && loaded?.first != null) {
                    practiceKanji = loaded.first!!.kanji
                    practiceStrokes = loaded.second
                }
                if (readingKanji == null && loaded?.first != null) {
                    readingKanji = loaded.first!!.kanji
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
                            selectedLevel = prefs.jlptLevel,
                            onSelectLevel = { level ->
                                scope.launch(Dispatchers.IO) {
                                    repository.userPrefs.setJlptLevel(level)
                                    repository.refreshIfDue(force = true)
                                    ShunkanWidget.updateAll(applicationContext)
                                }
                            },
                            onCompleteWithSurface = { surface ->
                                scope.launch(Dispatchers.IO) {
                                    repository.userPrefs.setSurfaceChoice(surface)
                                    repository.userPrefs.setHasCompletedOnboarding(true)
                                    repository.refreshIfDue(force = true)
                                    ShunkanWidget.updateAll(applicationContext)
                                }
                            }
                        )
                    }

                    else -> {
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
                                        label = { Text(MainTab.HOME.label) }
                                    )
                                    NavigationBarItem(
                                        selected = selectedTab == MainTab.PRACTICE,
                                        onClick = {
                                            if (practiceKanji == null && currentKanji != null) {
                                                practiceKanji = currentKanji!!.kanji
                                                practiceStrokes = currentStrokes
                                            }
                                            selectedTab = MainTab.PRACTICE
                                        },
                                        colors = navColors,
                                        icon = { Icon(Icons.Default.Edit, contentDescription = "Strokes") },
                                        label = { Text(MainTab.PRACTICE.label) }
                                    )
                                    NavigationBarItem(
                                        selected = selectedTab == MainTab.READING,
                                        onClick = {
                                            if (readingKanji == null && currentKanji != null) {
                                                readingKanji = currentKanji!!.kanji
                                            }
                                            selectedTab = MainTab.READING
                                        },
                                        colors = navColors,
                                        icon = { Icon(Icons.Default.CheckCircle, contentDescription = "Reading") },
                                        label = { Text(MainTab.READING.label) }
                                    )
                                    NavigationBarItem(
                                        selected = selectedTab == MainTab.SETTINGS,
                                        onClick = { selectedTab = MainTab.SETTINGS },
                                        colors = navColors,
                                        icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                                        label = { Text(MainTab.SETTINGS.label) }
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
                                        currentKanji = currentKanji,
                                        strokeData = currentStrokes,
                                        isSeeding = isSeeding,
                                        seedError = seedError,
                                        onOpenPractice = {
                                            currentKanji?.let {
                                                practiceKanji = it.kanji
                                                practiceStrokes = currentStrokes
                                            }
                                            selectedTab = MainTab.PRACTICE
                                        },
                                        onManualRefresh = {
                                            scope.launch(Dispatchers.IO) {
                                                repository.refreshIfDue(force = true)
                                                ShunkanWidget.updateAll(applicationContext)
                                            }
                                        },
                                        onRetrySeed = { retryTrigger++ }
                                    )

                                    MainTab.PRACTICE -> StrokePracticeScreen(
                                        kanji = practiceKanji ?: currentKanji?.kanji,
                                        strokeData = if (practiceKanji != null) practiceStrokes else currentStrokes,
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

                                    MainTab.READING -> ReadingQuizScreen(
                                        kanji = readingKanji ?: currentKanji?.kanji,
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
                                        onJlptLevelChange = { level ->
                                            scope.launch(Dispatchers.IO) {
                                                repository.userPrefs.setJlptLevel(level)
                                            }
                                        },
                                        onReviewRatioChange = { ratio ->
                                            scope.launch(Dispatchers.IO) {
                                                repository.userPrefs.setReviewRatio(ratio)
                                            }
                                        },
                                        onSurfaceChoiceChange = { choice ->
                                            scope.launch(Dispatchers.IO) {
                                                repository.userPrefs.setSurfaceChoice(choice)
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
