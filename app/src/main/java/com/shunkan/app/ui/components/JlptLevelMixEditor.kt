package com.shunkan.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shunkan.app.domain.JlptLevel
import com.shunkan.app.domain.LevelMixNormalizer
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JlptLevelMixEditor(
    levelWeights: Map<JlptLevel, Int>,
    availableCounts: Map<JlptLevel, Int>,
    onLevelWeightsChange: (Map<JlptLevel, Int>) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeWeights = LevelMixNormalizer.normalize(levelWeights)
    val selectedLevels = JlptLevel.entries.filter { it in activeWeights }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "JLPT Levels (Select one or more)",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            JlptLevel.entries.forEach { level ->
                val count = availableCounts[level]
                val isAvailable = if (availableCounts.isEmpty()) {
                    level == JlptLevel.N5 || level == JlptLevel.N4
                } else {
                    (count ?: 0) > 0
                }
                val isSelected = level in activeWeights
                val labelText = when {
                    count != null && count > 0 -> "${level.displayName} ($count)"
                    !isAvailable -> "${level.displayName} (Soon)"
                    else -> level.displayName
                }

                FilterChip(
                    selected = isSelected,
                    enabled = isAvailable || isSelected,
                    onClick = {
                        if (!isAvailable && !isSelected) return@FilterChip
                        val updated = LevelMixNormalizer.toggleLevel(activeWeights, level)
                        if (updated != activeWeights) {
                            onLevelWeightsChange(updated)
                        }
                    },
                    label = {
                        Text(
                            text = labelText,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                )
            }
        }

        if (selectedLevels.size == 1) {
            val sole = selectedLevels.first()
            Text(
                text = "Active mix: ${sole.displayName} 100% — only ${sole.displayName} kanji will appear.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Level Percentage Mix",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "Total: ${activeWeights.values.sum()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            selectedLevels.forEach { level ->
                val pct = activeWeights[level] ?: 0
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = level.displayName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "$pct%",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Slider(
                        value = pct.toFloat(),
                        onValueChange = { raw ->
                            val nextPct = raw.roundToInt().coerceIn(0, 100)
                            if (nextPct != pct) {
                                onLevelWeightsChange(
                                    LevelMixNormalizer.updatePercentage(activeWeights, level, nextPct)
                                )
                            }
                        },
                        valueRange = 0f..100f
                    )
                }
            }
        }
    }
}
