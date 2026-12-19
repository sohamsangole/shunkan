package com.shunkan.app.data.mindmap

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.shunkan.app.data.KanjiSeeder
import com.shunkan.app.data.StrokeRepository
import com.shunkan.app.data.UserPrefs
import com.shunkan.app.data.local.KanjiDao
import com.shunkan.app.data.local.KanjiDatabase
import com.shunkan.app.domain.JlptLevel
import com.shunkan.app.domain.MindmapLayoutEngine
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MindmapRepositoryAndLayoutTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var db: KanjiDatabase
    private lateinit var dao: KanjiDao
    private lateinit var dataStoreScope: TestScope
    private lateinit var userPrefs: UserPrefs
    private lateinit var mindmapRepo: MindmapRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, KanjiDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.kanjiDao()
        dataStoreScope = TestScope(UnconfinedTestDispatcher() + Job())
        val dataStore = PreferenceDataStoreFactory.create(
            scope = dataStoreScope,
            produceFile = { tempFolder.newFile("shunkan_mindmap_test.preferences_pb") }
        )
        userPrefs = UserPrefs(dataStore)
        mindmapRepo = MindmapRepository(context)
    }

    @After
    fun tearDown() {
        db.close()
        dataStoreScope.cancel()
    }

    @Test
    fun loadsAndHydratesN5MindmapWithZeroLayoutOverlaps() = runTest {
        KanjiSeeder(context, dao, userPrefs).seedIfNeeded()
        val allKanji = dao.allWithExamples()
        assertEquals(317, allKanji.size)

        val n5 = mindmapRepo.loadLevel(JlptLevel.N5, allKanji)
        assertNotNull(n5)
        n5!!

        assertEquals(145, n5.nodes.size)
        assertEquals(42, n5.trees.size)
        assertEquals(24, n5.bases.size)
        assertTrue(n5.nodes.values.all { it.jlpt == JlptLevel.N5 })

        val one = n5.nodes["k_001"]!!
        assertEquals("一", one.character)
        assertEquals("One", one.label)
        assertTrue(one.vocabulary.isNotEmpty())
        assertTrue(one.compounds.any { it.word == "一年生" })

        val see = n5.nodes["k_040"]!!
        assertTrue(see.compounds.any { it.word == "見本" })

        val extrasSummary = n5.summaryFor(n5.trees.last())
        assertTrue(extrasSummary.isExtras)
        assertEquals(25, extrasSummary.kanjiCount)

        val collectedIds = n5.trees.flatMap { n5.collectKanjiIds(it) }
        assertTrue(collectedIds.size >= 145)
        assertEquals(n5.nodes.keys, collectedIds.toSet())

        n5.trees.forEach { tree ->
            val treeIds = n5.collectKanjiIds(tree)
            assertEquals("Duplicate node inside tree ${tree.id}", treeIds.size, treeIds.toSet().size)
            val layout = MindmapLayoutEngine.layoutTree(tree)
            assertTrue(layout.nodes.isNotEmpty())
            assertNoOverlaps(layout.nodes.values.toList())
        }
    }

    @Test
    fun loadsAndHydratesN4MindmapWithoutN5StudyNodesAndWithValid2DLayout() = runTest {
        KanjiSeeder(context, dao, userPrefs).seedIfNeeded()
        val allKanji = dao.allWithExamples()

        val n4 = mindmapRepo.loadLevel(JlptLevel.N4, allKanji)
        assertNotNull(n4)
        n4!!

        assertEquals(172, n4.nodes.size)
        assertEquals(52, n4.trees.size)
        assertEquals(53, n4.bases.size)
        assertTrue("All study nodes in N4 mindmap must strictly be N4", n4.nodes.values.all { it.jlpt == JlptLevel.N4 })

        // Verify base anchors resolve N5 kanji symbol cleanly without adding N5 into n4.nodes
        val personBase = n4.bases["b_person"]!!
        assertEquals("k_018", personBase.baseId)
        assertEquals("人", personBase.baseKanjiChar)
        assertFalse("k_018" in n4.nodes)

        // Verify extraCombinations & linked N4 components
        val lend = n4.nodes["k_235"]!!
        assertEquals("貸", lend.character)
        assertTrue(lend.compounds.any { it.word == "貸切" })
        assertTrue(lend.components.any { it.linkedId == "k_163" })

        val extrasSummary = n4.summaryFor(n4.trees.last())
        assertTrue(extrasSummary.isExtras)
        assertEquals(17, extrasSummary.kanjiCount)

        val collectedIds = n4.trees.flatMap { n4.collectKanjiIds(it) }
        assertTrue(collectedIds.size >= 172)
        assertEquals(n4.nodes.keys, collectedIds.toSet())

        val lendTreeIndex = n4.firstTreeIndexContaining("k_235")
        assertTrue(lendTreeIndex >= 0)
        assertTrue(n4.treeContains(n4.trees[lendTreeIndex], "k_235"))
        assertTrue(n4.treeContains(n4.trees[lendTreeIndex], "k_163"))

        n4.trees.forEach { tree ->
            val treeIds = n4.collectKanjiIds(tree)
            assertEquals("Duplicate node inside tree ${tree.id}", treeIds.size, treeIds.toSet().size)
            val layout = MindmapLayoutEngine.layoutTree(tree)
            assertTrue(layout.nodes.isNotEmpty())
            assertNoOverlaps(layout.nodes.values.toList())
        }
    }

    @Test
    fun loadsStrokePathsForMindmapKanji() = runTest {
        val strokeRepo = StrokeRepository(context)
        strokeRepo.ensureLoaded()
        assertTrue(strokeRepo.strokesFor("一").isNotEmpty())
        assertTrue(strokeRepo.strokesFor("心").isNotEmpty())
        assertTrue(strokeRepo.strokesFor("貸").isNotEmpty())
    }

    @Test
    fun unsupportedLevelsReturnNullCleanly() = runTest {
        assertFalse(mindmapRepo.supportsLevel(JlptLevel.N3))
        assertNull(mindmapRepo.loadLevel(JlptLevel.N3, emptyList()))
    }

    private fun assertNoOverlaps(placed: List<com.shunkan.app.domain.PlacedMindmapNode>) {
        for (i in placed.indices) {
            val a = placed[i]
            for (j in i + 1 until placed.size) {
                val b = placed[j]
                val dx = abs(a.x - b.x)
                val dy = abs(a.y - b.y)
                val minX = (a.width + b.width) / 2f + 4f
                val minY = (a.height + b.height) / 2f + 16f
                assertFalse(
                    "Overlap detected between ${a.id} (${a.x},${a.y}) and ${b.id} (${b.x},${b.y})",
                    dx < minX && dy < minY
                )
            }
        }
    }
}
