package com.shunkan.app.data.mindmap

import android.content.Context
import com.shunkan.app.data.local.entities.KanjiWithExamples
import com.shunkan.app.domain.JlptLevel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.InputStream

class MindmapRepository(
    private val openAsset: (String) -> InputStream
) {
    constructor(context: Context) : this(
        openAsset = { fileName -> context.applicationContext.assets.open(fileName) }
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val cacheMutex = Mutex()
    private val rawCache = mutableMapOf<JlptLevel, MindmapAssetDto>()
    private val hydratedCache = mutableMapOf<JlptLevel, MindmapLevelData>()

    fun supportsLevel(level: JlptLevel): Boolean = assetFileName(level) != null

    fun supportedLevels(): Set<JlptLevel> = ASSET_FILES.keys

    suspend fun loadLevel(
        level: JlptLevel,
        allKanji: List<KanjiWithExamples>
    ): MindmapLevelData? {
        val fileName = assetFileName(level) ?: return null

        return cacheMutex.withLock {
            hydratedCache[level]?.let { return@withLock it }

            val asset = rawCache[level] ?: withContext(Dispatchers.IO) {
                openAsset(fileName).bufferedReader(Charsets.UTF_8).use { reader ->
                    json.decodeFromString<MindmapAssetDto>(reader.readText())
                }
            }.also { rawCache[level] = it }

            val hydrated = hydrateAsset(level, asset, allKanji)
            hydratedCache[level] = hydrated
            hydrated
        }
    }

    internal fun hydrateAsset(
        level: JlptLevel,
        asset: MindmapAssetDto,
        allKanji: List<KanjiWithExamples>
    ): MindmapLevelData {
        val kanjiById = allKanji.associateBy { it.kanji.id }
        val branchesById = asset.branches.associateBy { it.id }

        // Map characters ONLY for kanji belonging to this level's mind map so level boundaries stay strict.
        val levelCharToId = HashMap<Char, String>(asset.nodes.size)
        for (id in asset.nodes.keys) {
            val ch = kanjiById[id]?.kanji?.character?.firstOrNull() ?: continue
            levelCharToId[ch] = id
        }

        val bases = asset.bases.mapValues { (baseKey, dto) ->
            MindmapBase(
                id = baseKey,
                glyph = dto.glyph,
                label = dto.label,
                name = dto.name,
                meaning = dto.meaning,
                baseId = dto.baseId,
                baseKanjiChar = dto.baseId?.let { kanjiById[it]?.kanji?.character }
            )
        }

        val compoundsById = asset.nodes.keys.associateWith { mutableListOf<MindmapCompound>() }
        for (id in asset.nodes.keys) {
            val entry = kanjiById[id] ?: continue
            for (ex in entry.examples) {
                val partners = ex.word
                    .mapNotNull { ch -> levelCharToId[ch] }
                    .filter { pid -> pid != id }
                    .distinct()
                if (partners.isNotEmpty()) {
                    compoundsById[id]?.add(
                        MindmapCompound(
                            word = ex.word,
                            reading = ex.reading,
                            meaning = ex.meaning,
                            partnerIds = partners
                        )
                    )
                }
            }
        }
        for (ec in asset.extraCombinations) {
            val validIds = ec.kanjiIds.filter { it in asset.nodes }.distinct()
            for (id in validIds) {
                val partners = validIds.filter { it != id }
                if (partners.isNotEmpty()) {
                    compoundsById[id]?.add(
                        MindmapCompound(
                            word = ec.word,
                            reading = ec.reading,
                            meaning = ec.meaning,
                            partnerIds = partners
                        )
                    )
                }
            }
        }

        val nodes = LinkedHashMap<String, HydratedMindmapNode>(asset.nodes.size)
        for ((id, dto) in asset.nodes) {
            val raw = kanjiById[id] ?: continue
            val dedupCompounds = compoundsById[id]
                .orEmpty()
                .distinctBy { it.word }

            nodes[id] = HydratedMindmapNode(
                id = id,
                character = raw.kanji.character,
                label = dto.label,
                branch = branchesById[dto.branch],
                jlpt = JlptLevel.fromString(raw.kanji.jlpt),
                meanings = raw.kanji.meanings,
                contextual = dto.contextual,
                onyomi = raw.kanji.onyomi,
                kunyomi = raw.kanji.kunyomi,
                strokeCount = raw.kanji.strokeCount,
                radical = dto.radical,
                components = dto.components.map { comp ->
                    HydratedComponent(
                        glyph = comp.glyph,
                        name = comp.name,
                        meaning = comp.meaning,
                        role = comp.role,
                        linkedId = comp.linkedId?.takeIf { it in asset.nodes },
                        baseId = comp.baseId,
                        baseKanjiChar = comp.baseId?.let { kanjiById[it]?.kanji?.character }
                    )
                },
                related = dto.related.filter { it.id in asset.nodes },
                associations = dto.associations,
                vocabulary = raw.examples,
                compounds = dedupCompounds
            )
        }

        fun toTreeNode(dto: MindmapTreeNodeDto): MindmapTreeNode {
            return MindmapTreeNode(
                id = dto.id,
                isBase = dto.id in bases,
                children = dto.children.map(::toTreeNode)
            )
        }
        val trees = asset.trees.map(::toTreeNode)

        val edgeMap = LinkedHashMap<String, MindmapEdge>()
        val edgesById = nodes.keys.associateWith { mutableListOf<MindmapEdge>() }
        fun pushEdge(a: String, b: String, type: String, label: String) {
            if (a == b || a !in nodes || b !in nodes) return
            val (u, v) = if (a < b) a to b else b to a
            val key = "$u|$v|$type"
            if (key !in edgeMap) {
                val edge = MindmapEdge(sourceId = u, targetId = v, type = type, label = label)
                edgeMap[key] = edge
                edgesById[u]?.add(edge)
                edgesById[v]?.add(edge)
            }
        }

        for (node in nodes.values) {
            for (rel in node.related) {
                pushEdge(node.id, rel.id, rel.type, rel.label)
            }
            for (comp in node.components) {
                comp.linkedId?.let { linked ->
                    pushEdge(node.id, linked, TYPE_SHARED_COMPONENT, "part ${comp.glyph}")
                }
            }
            for (compWord in node.compounds) {
                for (pid in compWord.partnerIds) {
                    pushEdge(node.id, pid, TYPE_COMPOUND, "${compWord.word} (${compWord.meaning})")
                }
            }
        }

        return MindmapLevelData(
            level = level,
            branches = asset.branches,
            bases = bases,
            trees = trees,
            nodes = nodes,
            edgesById = edgesById
        )
    }

    companion object {
        const val TYPE_SHARED_COMPONENT = "shared_component"
        const val TYPE_COMPOUND = "compound"
        const val TYPE_ANTONYM = "antonym"

        private val ASSET_FILES = mapOf(
            JlptLevel.N5 to "kanji_mindmap_n5.json",
            JlptLevel.N4 to "kanji_mindmap_n4.json"
        )

        fun assetFileName(level: JlptLevel): String? = ASSET_FILES[level]
    }
}
