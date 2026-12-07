package com.example.happywifehappylifeapp.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Work
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.happywifehappylifeapp.data.model.AppStateData
import com.example.happywifehappylifeapp.data.model.ContextInsight
import com.example.happywifehappylifeapp.data.model.InsightSource
import com.example.happywifehappylifeapp.ui.theme.FacebookBlue
import com.example.happywifehappylifeapp.ui.theme.GooglePhotosCoral
import com.example.happywifehappylifeapp.ui.theme.LinkedInBlue
import com.example.happywifehappylifeapp.ui.theme.NoteTeal

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MemoriesScreen(
    state: AppStateData,
    isBusy: Boolean,
    onPickGooglePhotos: () -> Unit,
    onScanDevicePhotos: () -> Unit,
    onSyncGooglePhotosCloud: () -> Unit,
    onOpenFacebookReader: () -> Unit,
    onOpenLinkedInReader: () -> Unit,
    onPickSocialScreenshot: (InsightSource) -> Unit,
    onAddManualInsight: (title: String, summary: String, source: InsightSource, location: String?) -> Unit,
    onReanalyzeInsight: (ContextInsight) -> Unit,
    onTogglePin: (String) -> Unit,
    onDeleteInsight: (String) -> Unit,
    onCraftFromSource: (InsightSource) -> Unit,
    onLoadSampleDemo: () -> Unit
) {
    var selectedFilter by remember { mutableStateOf<InsightSource?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }
    var importInitialSource by remember { mutableStateOf(InsightSource.FACEBOOK) }

    val filteredInsights = remember(state.insights, selectedFilter) {
        val list = if (selectedFilter == null) {
            state.insights
        } else {
            state.insights.filter { it.source == selectedFilter }
        }
        list.sortedByDescending { if (it.isPinned) Long.MAX_VALUE else it.timestampMillis }
    }

    val activeAiLabel = if (state.settings.geminiApiKey.isNotBlank()) {
        "Gemini 2.5 Flash Multimodal Vision + ML Kit Active"
    } else {
        "On-Device ML Kit Vision Active (Add Gemini Key in Profile for full LLM Vision)"
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Memories & Social AI", style = MaterialTheme.typography.headlineMedium)
                Text(
                    text = activeAiLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        if (isBusy) {
            item {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }

        // Google Photos & AI Vision Card
        item {
            ElevatedCard(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.PhotoLibrary,
                            contentDescription = null,
                            tint = GooglePhotosCoral
                        )
                        Column {
                            Text("Google Photos + AI Vision", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "Analyzes what's visually happening in the photo + EXIF date & GPS location",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onPickGooglePhotos,
                            enabled = !isBusy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Pick & Analyze")
                        }
                        FilledTonalButton(
                            onClick = onScanDevicePhotos,
                            enabled = !isBusy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Scan Name")
                        }
                    }

                    if (state.settings.googlePhotosAccessToken.isNotBlank()) {
                        OutlinedButton(
                            onClick = onSyncGooglePhotosCloud,
                            enabled = !isBusy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Sync Google Photos Cloud API")
                        }
                    }
                }
            }
        }

        // Facebook & LinkedIn Authenticated Reader + Screenshot AI Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SocialConnectorCard(
                    title = "Facebook",
                    accentColor = FacebookBlue,
                    subtitle = "In-app login avoids Facebook scraping blocks",
                    isBusy = isBusy,
                    onOpenBrowserReader = onOpenFacebookReader,
                    onScanScreenshot = { onPickSocialScreenshot(InsightSource.FACEBOOK) },
                    onQuickImport = {
                        importInitialSource = InsightSource.FACEBOOK
                        showImportDialog = true
                    },
                    modifier = Modifier.weight(1f)
                )

                SocialConnectorCard(
                    title = "LinkedIn",
                    accentColor = LinkedInBlue,
                    subtitle = "In-app reader & AI milestone extractor",
                    isBusy = isBusy,
                    onOpenBrowserReader = onOpenLinkedInReader,
                    onScanScreenshot = { onPickSocialScreenshot(InsightSource.LINKEDIN) },
                    onQuickImport = {
                        importInitialSource = InsightSource.LINKEDIN
                        showImportDialog = true
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Share Sheet Tip Banner
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = "Tip: Use 'Open & AI-Read' to log into Facebook once inside the app and capture her posts without block errors, or upload a post screenshot for AI OCR!",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Filter Chips + Add Note
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Collected Context (${filteredInsights.size})",
                    style = MaterialTheme.typography.titleMedium
                )
                TextButton(
                    onClick = {
                        importInitialSource = InsightSource.MANUAL_NOTE
                        showImportDialog = true
                    }
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add Note")
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = selectedFilter == null,
                    onClick = { selectedFilter = null },
                    label = { Text("All") }
                )
                InsightSource.entries.forEach { source ->
                    FilterChip(
                        selected = selectedFilter == source,
                        onClick = { selectedFilter = if (selectedFilter == source) null else source },
                        label = { Text(source.displayName) }
                    )
                }
            }
        }

        if (filteredInsights.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("No memories in this view yet", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Pick photos from Google Photos for AI Vision analysis, or use 'Open & AI-Read' on Facebook/LinkedIn.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FilledTonalButton(onClick = onLoadSampleDemo) {
                            Text("Load Sample Memories")
                        }
                    }
                }
            }
        } else {
            items(filteredInsights, key = { it.id }) { insight ->
                MemoryCard(
                    insight = insight,
                    isBusy = isBusy,
                    onReanalyze = { onReanalyzeInsight(insight) },
                    onTogglePin = { onTogglePin(insight.id) },
                    onDelete = { onDeleteInsight(insight.id) },
                    onCraftNow = { onCraftFromSource(insight.source) }
                )
            }
        }
    }

    if (showImportDialog) {
        QuickImportInsightDialog(
            initialSource = importInitialSource,
            onDismiss = { showImportDialog = false },
            onSave = { title, summary, source, location ->
                onAddManualInsight(title, summary, source, location)
                showImportDialog = false
            }
        )
    }
}

@Composable
private fun SocialConnectorCard(
    title: String,
    accentColor: Color,
    subtitle: String,
    isBusy: Boolean,
    onOpenBrowserReader: () -> Unit,
    onScanScreenshot: () -> Unit,
    onQuickImport: () -> Unit,
    modifier: Modifier = Modifier
) {
    ElevatedCard(shape = RoundedCornerShape(18.dp), modifier = modifier) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = if (title == "LinkedIn") Icons.Default.Work else Icons.Default.Language,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(20.dp)
                )
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onOpenBrowserReader,
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Text("Open & AI-Read")
            }
            FilledTonalButton(
                onClick = onScanScreenshot,
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Default.DocumentScanner, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("Screenshot AI")
            }
            OutlinedButton(
                onClick = onQuickImport,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Text("Paste Post")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MemoryCard(
    insight: ContextInsight,
    isBusy: Boolean,
    onReanalyze: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit,
    onCraftNow: () -> Unit
) {
    val sourceColor = when (insight.source) {
        InsightSource.FACEBOOK -> FacebookBlue
        InsightSource.LINKEDIN -> LinkedInBlue
        InsightSource.GOOGLE_PHOTOS -> GooglePhotosCoral
        InsightSource.MANUAL_NOTE -> NoteTeal
    }

    ElevatedCard(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = sourceColor.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = insight.source.displayName,
                            color = sourceColor,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    if (!insight.aiAnalyzedBy.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = insight.aiAnalyzedBy,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onReanalyze, enabled = !isBusy, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Re-analyze with AI",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onTogglePin, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = if (insight.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                            contentDescription = if (insight.isPinned) "Unpin memory" else "Pin memory",
                            tint = if (insight.isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Delete memory",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (!insight.photoUri.isNullOrBlank()) {
                AsyncImage(
                    model = insight.photoUri,
                    contentDescription = insight.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
            }

            Text(
                text = insight.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            Text(
                text = insight.summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!insight.aiContextSummary.isNullOrBlank() && insight.aiContextSummary != insight.summary) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "AI Understanding: ${insight.aiContextSummary}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            val displayTags = (insight.detectedLabels + insight.matchedKeywords).distinct().take(5)
            if (!insight.locationLabel.isNullOrBlank() || displayTags.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (!insight.locationLabel.isNullOrBlank()) {
                        AssistChip(
                            onClick = {},
                            leadingIcon = {
                                Icon(Icons.Default.LocationOn, contentDescription = null, modifier = Modifier.size(14.dp))
                            },
                            label = { Text(insight.locationLabel) }
                        )
                    }
                    displayTags.forEach { tag ->
                        AssistChip(
                            onClick = {},
                            label = { Text(tag) }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = listOfNotNull(
                        insight.dateLabel.takeIf { it.isNotBlank() },
                        if (insight.usedCount == 0) "Fresh" else "Used ${insight.usedCount}x"
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(onClick = onCraftNow) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Draft from This")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickImportInsightDialog(
    initialSource: InsightSource,
    onDismiss: () -> Unit,
    onSave: (title: String, summary: String, source: InsightSource, location: String?) -> Unit
) {
    var source by remember { mutableStateOf(initialSource) }
    var title by remember { mutableStateOf("") }
    var summary by remember { mutableStateOf("") }
    var location by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("AI Analyze Post or Highlight") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(InsightSource.FACEBOOK, InsightSource.LINKEDIN, InsightSource.MANUAL_NOTE).forEach { src ->
                        FilterChip(
                            selected = source == src,
                            onClick = { source = src },
                            label = { Text(src.displayName) }
                        )
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Short Title (Optional — AI will generate if blank)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = summary,
                    onValueChange = { summary = it },
                    label = { Text("Paste post text or memory") },
                    placeholder = { Text("AI will analyze her mood, topic & best messaging angle...") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = location,
                    onValueChange = { location = it },
                    label = { Text("Location (Optional)") },
                    placeholder = { Text("e.g. Carmel, CA") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(title, summary, source, location) },
                enabled = summary.isNotBlank()
            ) {
                Text("AI Analyze & Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
