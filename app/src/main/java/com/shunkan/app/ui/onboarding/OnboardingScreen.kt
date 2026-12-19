package com.shunkan.app.ui.onboarding

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shunkan.app.data.SurfaceChoice
import com.shunkan.app.domain.JlptLevel
import com.shunkan.app.ui.components.JlptLevelMixEditor
import com.shunkan.app.ui.launchLiveWallpaperPicker

@Composable
fun OnboardingScreen(
    levelWeights: Map<JlptLevel, Int>,
    availableCounts: Map<JlptLevel, Int>,
    onLevelWeightsChange: (Map<JlptLevel, Int>) -> Unit,
    onCompleteWithSurface: (SurfaceChoice) -> Unit
) {
    val context = LocalContext.current
    var showWidgetGuide by remember { mutableStateOf(false) }
    var wallpaperLaunchFailed by remember { mutableStateOf(false) }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 24.dp, vertical = 20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Shunkan",
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp
            )

            Text(
                text = "Passive Kanji flashcards on your lockscreen with animated stroke order and zero notifications or alarms.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                JlptLevelMixEditor(
                    levelWeights = levelWeights,
                    availableCounts = availableCounts,
                    onLevelWeightsChange = onLevelWeightsChange,
                    modifier = Modifier.padding(16.dp)
                )
            }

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
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "How lockscreen display works",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Live Wallpaper (Primary): Works on all devices and prepares the next kanji on screen-off. Note: Android also renders live wallpaper behind home-screen icons.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Lockscreen Widget (Android 14+): Appears where placed via the system widget picker and refreshes after unlock.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Button(
                onClick = {
                    val launched = launchLiveWallpaperPicker(context)
                    wallpaperLaunchFailed = !launched
                    onCompleteWithSurface(SurfaceChoice.WALLPAPER)
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Set as Live Wallpaper")
            }

            if (wallpaperLaunchFailed) {
                Text(
                    text = "Could not open wallpaper picker automatically. Open your system Wallpaper settings and choose Shunkan under Live Wallpapers.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            OutlinedButton(
                onClick = { showWidgetGuide = !showWidgetGuide },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Use Lockscreen Widget instead")
            }

            if (showWidgetGuide) {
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
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Add Shunkan Widget (Android 14+)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "1. Long-press your lock screen (or home screen) and tap Widgets.\n" +
                                "2. Find Shunkan in the widget list.\n" +
                                "3. Place the 2x2 flashcard widget.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = { onCompleteWithSurface(SurfaceChoice.WIDGET) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Continue with Widget")
                        }
                    }
                }
            }

            TextButton(
                onClick = { onCompleteWithSurface(SurfaceChoice.WALLPAPER) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Skip setup for now")
            }
        }
    }
}
