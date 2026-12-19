package com.shunkan.app.data.mindmap

import com.shunkan.app.data.local.entities.ExampleEntity
import com.shunkan.app.domain.JlptLevel
import kotlinx.serialization.Serializable

@Serializable
data class MindmapAssetDto(
    val schemaVersion: Int = 1,
    val level: String,
    val branches: List<MindmapBranchDto> = emptyList(),
    val bases: Map<String, MindmapBaseDto> = emptyMap(),
    val trees: List<MindmapTreeNodeDto> = emptyList(),
    val nodes: Map<String, MindmapNodeDto> = emptyMap(),
    val extraCombinations: List<MindmapExtraCombinationDto> = emptyList()
)

@Serializable
data class MindmapBranchDto(
    val id: String,
    val name: String,
    val jp: String,
    val desc: String
)

@Serializable
data class MindmapBaseDto(
    val glyph: String,
    val label: String,
    val name: String,
    val meaning: String,
    val baseId: String? = null
)

@Serializable
data class MindmapTreeNodeDto(
    val id: String,
    val children: List<MindmapTreeNodeDto> = emptyList()
)

@Serializable
data class MindmapRadicalDto(
    val glyph: String,
    val name: String,
    val meaning: String
)

@Serializable
data class MindmapComponentDto(
    val glyph: String,
    val name: String,
    val meaning: String,
    val role: String,
    val linkedId: String? = null,
    val baseId: String? = null
)

@Serializable
data class MindmapRelationDto(
    val id: String,
    val type: String,
    val label: String
)

@Serializable
data class MindmapAssociationsDto(
    val visual: String,
    val conceptual: String,
    val mnemonic: String
)

@Serializable
data class MindmapNodeDto(
    val label: String,
    val branch: String,
    val contextual: String,
    val radical: MindmapRadicalDto,
    val components: List<MindmapComponentDto> = emptyList(),
    val related: List<MindmapRelationDto> = emptyList(),
    val associations: MindmapAssociationsDto
)

@Serializable
data class MindmapExtraCombinationDto(
    val word: String,
    val reading: String,
    val meaning: String,
    val kanjiIds: List<String> = emptyList()
)

data class MindmapBase(
    val id: String,
    val glyph: String,
    val label: String,
    val name: String,
    val meaning: String,
    val baseId: String?,
    val baseKanjiChar: String?
)

data class MindmapTreeNode(
    val id: String,
    val isBase: Boolean,
    val children: List<MindmapTreeNode>
)

data class HydratedComponent(
    val glyph: String,
    val name: String,
    val meaning: String,
    val role: String,
    val linkedId: String?,
    val baseId: String?,
    val baseKanjiChar: String?
)

data class MindmapCompound(
    val word: String,
    val reading: String,
    val meaning: String,
    val partnerIds: List<String>
)

data class MindmapEdge(
    val sourceId: String,
    val targetId: String,
    val type: String,
    val label: String
)

data class HydratedMindmapNode(
    val id: String,
    val character: String,
    val label: String,
    val branch: MindmapBranchDto?,
    val jlpt: JlptLevel,
    val meanings: List<String>,
    val contextual: String,
    val onyomi: List<String>,
    val kunyomi: List<String>,
    val strokeCount: Int,
    val radical: MindmapRadicalDto,
    val components: List<HydratedComponent>,
    val related: List<MindmapRelationDto>,
    val associations: MindmapAssociationsDto,
    val vocabulary: List<ExampleEntity>,
    val compounds: List<MindmapCompound>
)

data class MindmapTreeSummary(
    val rootId: String,
    val glyph: String,
    val label: String,
    val kanjiCount: Int,
    val isExtras: Boolean
)

data class MindmapLevelData(
    val level: JlptLevel,
    val branches: List<MindmapBranchDto>,
    val bases: Map<String, MindmapBase>,
    val trees: List<MindmapTreeNode>,
    val nodes: Map<String, HydratedMindmapNode>,
    val edgesById: Map<String, List<MindmapEdge>>
) {
    fun summaryFor(root: MindmapTreeNode): MindmapTreeSummary {
        val count = countKanjiIn(root)
        val base = bases[root.id]
        if (base != null) {
            return MindmapTreeSummary(
                rootId = root.id,
                glyph = base.glyph,
                label = base.label,
                kanjiCount = count,
                isExtras = root.id == EXTRAS_ROOT_ID
            )
        }
        val kanji = nodes[root.id]
        return MindmapTreeSummary(
            rootId = root.id,
            glyph = kanji?.character ?: root.id,
            label = kanji?.label ?: root.id,
            kanjiCount = count,
            isExtras = false
        )
    }

    fun treeContains(root: MindmapTreeNode, targetId: String): Boolean {
        if (root.id == targetId) return true
        return root.children.any { treeContains(it, targetId) }
    }

    fun firstTreeIndexContaining(targetId: String): Int =
        trees.indexOfFirst { treeContains(it, targetId) }

    fun collectKanjiIds(root: MindmapTreeNode): List<String> {
        val out = mutableListOf<String>()
        fun walk(node: MindmapTreeNode) {
            if (node.id in nodes) out.add(node.id)
            node.children.forEach(::walk)
        }
        walk(root)
        return out
    }

    private fun countKanjiIn(node: MindmapTreeNode): Int {
        var sum = if (node.id in nodes) 1 else 0
        for (ch in node.children) sum += countKanjiIn(ch)
        return sum
    }

    companion object {
        const val EXTRAS_ROOT_ID = "b_extras"
    }
}
