package com.shunkan.app.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shunkan.app.data.AppAccentColor
import com.shunkan.app.data.SurfaceChoice
import com.shunkan.app.data.UserPreferencesState
import com.shunkan.app.domain.JlptLevel
import com.shunkan.app.ui.launchLiveWallpaperPicker
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    prefs: UserPreferencesState,
    onBack: (() -> Unit)? = null,
    onJlptLevelChange: (JlptLevel) -> Unit,
    onReviewRatioChange: (Double) -> Unit,
    onSurfaceChoiceChange: (SurfaceChoice) -> Unit,
    onShowOnHomeScreenChange: (Boolean) -> Unit,
    onDarkModeChange: (Boolean) -> Unit,
    onPrimaryColorChange: (AppAccentColor) -> Unit,
    onReopenOnboarding: () -> Unit
) {
    val context = LocalContext.current
    var levelMenuExpanded by remember { mutableStateOf(false) }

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
                        text = "Settings",
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.3).sp
                    )
                },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back"
                            )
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
                .padding(horizontal = 20.dp, vertical = 10.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Section: Study Deck
            SettingsSection(title = "Study Deck") {
                Text(
                    text = "Target JLPT Level",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )

                ExposedDropdownMenuBox(
                    expanded = levelMenuExpanded,
                    onExpandedChange = { levelMenuExpanded = !levelMenuExpanded }
                ) {
                    OutlinedTextField(
                        value = levelDisplayLabel(prefs.jlptLevel),
                        onValueChange = {},
                        readOnly = true,
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = levelMenuExpanded)
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                    )

                    ExposedDropdownMenu(
                        expanded = levelMenuExpanded,
                        onDismissRequest = { levelMenuExpanded = false }
                    ) {
                        JlptLevel.entries.forEach { level ->
                            DropdownMenuItem(
                                text = { Text(levelDisplayLabel(level)) },
                                onClick = {
                                    onJlptLevelChange(level)
                                    levelMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                Text(
                    text = "Dataset bundled: N5 (145) & N4 (172). N3-N1 fall back to available kanji until expanded.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                val ratioPercent = (prefs.reviewRatio * 100).roundToInt()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Lower-Level Review Ratio",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "$ratioPercent%",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Slider(
                    value = prefs.reviewRatio.toFloat(),
                    onValueChange = { value ->
                        val snapped = (value * 20).roundToInt() / 20.0
                        onReviewRatioChange(snapped.coerceIn(0.10, 0.40))
                    },
                    valueRange = 0.10f..0.40f,
                    steps = 5
                )

                Text(
                    text = mixSummary(prefs.jlptLevel, ratioPercent),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Section: Appearance (Primary Color + Dark/Light Mode)
            SettingsSection(title = "Appearance") {
                Text(
                    text = "Primary Color",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppAccentColor.entries.forEach { accent ->
                        val selected = prefs.primaryColor == accent
                        val swatchColor = Color(
                            if (prefs.darkMode) accent.darkPrimaryHex else accent.lightPrimaryHex
                        )
                        val checkColor = Color(
                            if (prefs.darkMode) accent.darkOnPrimaryHex else accent.lightOnPrimaryHex
                        )

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onPrimaryColorChange(accent) }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(swatchColor)
                                    .then(
                                        if (selected) {
                                            Modifier.border(
                                                width = 2.dp,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                shape = CircleShape
                                            )
                                        } else {
                                            Modifier
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = accent.label,
                                        tint = checkColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Text(
                                text = accent.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onDarkModeChange(!prefs.darkMode) },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp)
                    ) {
                        Text(
                            text = "Dark Mode",
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = "Lockscreen surfaces remain OLED black for contrast.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = prefs.darkMode,
                        onCheckedChange = onDarkModeChange
                    )
                }
            }

            // Section: Lockscreen Surface
            SettingsSection(title = "Lockscreen Surface") {
                SurfaceChoice.entries.forEach { choice ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSurfaceChoiceChange(choice) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = prefs.surfaceChoice == choice,
                            onClick = { onSurfaceChoiceChange(choice) }
                        )
                        Column(modifier = Modifier.padding(start = 8.dp)) {
                            Text(
                                text = choice.label,
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = when (choice) {
                                    SurfaceChoice.WALLPAPER -> "Primary - Animates on wake, prepares on screen-off"
                                    SurfaceChoice.WIDGET -> "Android 14+ lockscreen or home widget"
                                    SurfaceChoice.BOTH -> "Syncs current kanji across both surfaces"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (prefs.surfaceChoice != SurfaceChoice.WIDGET) {
                    OutlinedButton(
                        onClick = { launchLiveWallpaperPicker(context) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Open Live Wallpaper Picker")
                    }
                }

                if (prefs.surfaceChoice != SurfaceChoice.WALLPAPER) {
                    Text(
                        text = "Widget tip: Long-press lock screen or home screen -> Widgets -> Shunkan.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = prefs.surfaceChoice != SurfaceChoice.WIDGET) {
                            onShowOnHomeScreenChange(!prefs.showOnHomeScreen)
                        },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp)
                    ) {
                        Text(
                            text = "Show on home screen (Wallpaper)",
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Text(
                            text = "Android live wallpapers render behind home-screen icons as well as on the lockscreen.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = prefs.showOnHomeScreen,
                        onCheckedChange = onShowOnHomeScreenChange,
                        enabled = prefs.surfaceChoice != SurfaceChoice.WIDGET
                    )
                }
            }

            OutlinedButton(
                onClick = onReopenOnboarding,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Re-open Setup Guide")
            }

            Text(
                text = "Kanji stroke order vectors by KanjiVG (CC BY-SA 3.0).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 4.dp)
        )
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                content()
            }
        }
    }
}

private fun levelDisplayLabel(level: JlptLevel): String = when (level) {
    JlptLevel.N5 -> "N5 (Beginner - 145 bundled)"
    JlptLevel.N4 -> "N4 (Elementary - 172 bundled)"
    JlptLevel.N3 -> "N3 (Intermediate - fallback to N5/N4)"
    JlptLevel.N2 -> "N2 (Upper-Int - fallback to N5/N4)"
    JlptLevel.N1 -> "N1 (Advanced - fallback to N5/N4)"
}

private fun mixSummary(level: JlptLevel, reviewPct: Int): String = when (level) {
    JlptLevel.N5 -> "Mix at N5: 100% N5."
    JlptLevel.N4 -> "Mix at N4: ${100 - reviewPct}% N4, $reviewPct% N5."
    else -> {
        val prevPct = reviewPct / 2
        val restPct = reviewPct - prevPct
        val prevName = level.previous()?.displayName ?: "lower"
        "Mix at ${level.displayName}: ${100 - reviewPct}% ${level.displayName}, $prevPct% $prevName, $restPct% rest lower."
    }
}
