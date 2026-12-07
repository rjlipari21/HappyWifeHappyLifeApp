package com.example.happywifehappylifeapp.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.happywifehappylifeapp.data.model.AppStateData
import com.example.happywifehappylifeapp.data.model.GeneratedMessage
import com.example.happywifehappylifeapp.data.model.MessageStatus
import com.example.happywifehappylifeapp.data.model.MessageTone
import com.example.happywifehappylifeapp.worker.ScheduleCoordinator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    state: AppStateData,
    selectedTone: MessageTone,
    includePhoto: Boolean,
    activeDraft: GeneratedMessage?,
    isBusy: Boolean,
    onSelectTone: (MessageTone) -> Unit,
    onToggleIncludePhoto: (Boolean) -> Unit,
    onGenerateMessage: () -> Unit,
    onUpdateDraftBody: (String) -> Unit,
    onClearDraftPhoto: () -> Unit,
    onSendViaComposer: (GeneratedMessage) -> Unit,
    onSendDirectSms: (GeneratedMessage) -> Unit,
    onSelectMessage: (GeneratedMessage) -> Unit,
    onDeleteMessage: (String) -> Unit,
    onNavigateToProfile: () -> Unit,
    onNavigateToMemories: () -> Unit,
    onLoadSampleDemo: () -> Unit
) {
    val photoCount = state.insights.count { !it.photoUri.isNullOrBlank() }
    val sentCount = state.messages.count { it.status == MessageStatus.SENT }
    val nextScheduleSummary = ScheduleCoordinator.formatNextTriggerSummary(state.schedules)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Hero Header Card
        item {
            HeroBannerCard(
                partnerName = state.profile.fullName,
                nextScheduleSummary = nextScheduleSummary,
                memoriesCount = state.insights.size,
                photosCount = photoCount,
                sentCount = sentCount,
                isConfigured = state.profile.isConfigured,
                onSetupProfile = onNavigateToProfile,
                onLoadSample = onLoadSampleDemo
            )
        }

        // Message Composer Controls
        item {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Craft Custom Message",
                            style = MaterialTheme.typography.titleLarge
                        )
                    }

                    Text(
                        text = "Blends her profile, Facebook & LinkedIn highlights, and matching Google Photos memories into a unique text.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MessageTone.entries.forEach { tone ->
                            FilterChip(
                                selected = selectedTone == tone,
                                onClick = { onSelectTone(tone) },
                                label = { Text(tone.displayName) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Image,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Column {
                                Text(
                                    text = "Include matched photo memory",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = if (photoCount > 0) "$photoCount matched photos available" else "Import photos in Memories tab",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = includePhoto,
                            onCheckedChange = onToggleIncludePhoto
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onGenerateMessage,
                            enabled = !isBusy,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(if (activeDraft == null) "Generate Message" else "Generate New")
                        }

                        if (state.insights.isEmpty()) {
                            FilledTonalButton(onClick = onNavigateToMemories) {
                                Text("Add Memories")
                            }
                        }
                    }
                }
            }
        }

        // Active Draft / Preview Card
        if (activeDraft != null) {
            item {
                ActiveDraftCard(
                    draft = activeDraft,
                    partnerPhone = state.profile.phoneNumber,
                    onUpdateBody = onUpdateDraftBody,
                    onClearPhoto = onClearDraftPhoto,
                    onRegenerate = onGenerateMessage,
                    onSendComposer = { onSendViaComposer(activeDraft) },
                    onSendDirectSms = { onSendDirectSms(activeDraft) }
                )
            }
        }

        // Recent & Scheduled Queue
        item {
            Text(
                text = "Recent & Scheduled Messages",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        if (state.messages.isEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "No messages crafted yet",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Tap 'Generate Message' above or enable a weekly schedule to start crafting sweet, personalized texts.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(state.messages.take(12), key = { it.id }) { msg ->
                MessageHistoryItem(
                    message = msg,
                    isSelected = activeDraft?.id == msg.id,
                    onClick = { onSelectMessage(msg) },
                    onDelete = { onDeleteMessage(msg.id) }
                )
            }
        }
    }
}

@Composable
private fun HeroBannerCard(
    partnerName: String,
    nextScheduleSummary: String,
    memoriesCount: Int,
    photosCount: Int,
    sentCount: Int,
    isConfigured: Boolean,
    onSetupProfile: () -> Unit,
    onLoadSample: () -> Unit
) {
    val gradient = Brush.linearGradient(
        colors = listOf(
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.tertiary
        )
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(gradient)
                .padding(20.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.2f),
                        modifier = Modifier.size(42.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Favorite,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isConfigured) "For $partnerName" else "Happy Wife, Happy Life",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f),
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = nextScheduleSummary,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatPill("Memories", memoriesCount.toString(), Modifier.weight(1f))
                    StatPill("Photos", photosCount.toString(), Modifier.weight(1f))
                    StatPill("Sent", sentCount.toString(), Modifier.weight(1f))
                }

                if (!isConfigured) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onSetupProfile,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Set Up Partner")
                        }
                        OutlinedButton(
                            onClick = onLoadSample,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "Try Sample Data",
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatPill(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.16f)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f)
            )
        }
    }
}

@Composable
private fun ActiveDraftCard(
    draft: GeneratedMessage,
    partnerPhone: String,
    onUpdateBody: (String) -> Unit,
    onClearPhoto: () -> Unit,
    onRegenerate: () -> Unit,
    onSendComposer: () -> Unit,
    onSendDirectSms: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Ready to Send · ${draft.tone.displayName}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Drafted by: ${draft.generatedBy}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = "Inspired by: ${draft.contextReason}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onRegenerate) {
                    Icon(Icons.Default.Refresh, contentDescription = "Regenerate message")
                }
            }

            if (!draft.aiInsightUsed.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = draft.aiInsightUsed,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            if (!draft.attachedPhotoUri.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .clip(RoundedCornerShape(14.dp))
                ) {
                    AsyncImage(
                        model = draft.attachedPhotoUri,
                        contentDescription = "Matched photo memory",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                    ) {
                        IconButton(
                            onClick = onClearPhoto,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Remove photo attachment",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp)
                    ) {
                        Text(
                            text = "Matched Photo Attached",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            OutlinedTextField(
                value = draft.body,
                onValueChange = onUpdateBody,
                label = { Text("Customize message before sending") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
                maxLines = 6,
                shape = RoundedCornerShape(14.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onSendComposer,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (draft.attachedPhotoUri != null) "Send Text + Photo" else "Open in Messages")
                }

                if (partnerPhone.isNotBlank() && draft.attachedPhotoUri == null) {
                    FilledTonalButton(onClick = onSendDirectSms) {
                        Icon(Icons.Default.Sms, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Direct SMS")
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageHistoryItem(
    message: GeneratedMessage,
    isSelected: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val timeLabel = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
        .format(Date(message.sentAtMillis ?: message.createdAtMillis))

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (message.status == MessageStatus.SENT) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Sent",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    AssistChip(
                        onClick = onClick,
                        label = {
                            Text(
                                when (message.status) {
                                    MessageStatus.SENT -> "Sent"
                                    MessageStatus.SCHEDULED_READY -> "Scheduled Ready"
                                    MessageStatus.DRAFT -> "Draft"
                                    MessageStatus.DISMISSED -> "Dismissed"
                                }
                            )
                        }
                    )
                    if (!message.attachedPhotoUri.isNullOrBlank()) {
                        Icon(
                            imageVector = Icons.Default.Image,
                            contentDescription = "Has photo",
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Delete message",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Text(
                text = message.body,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            Text(
                text = message.contextReason,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@androidx.compose.ui.tooling.preview.Preview(showBackground = true)
@Composable
private fun HomeScreenPreview() {
    com.example.happywifehappylifeapp.ui.theme.HappyWifeHappyLifeAppTheme {
        val sampleProfile = com.example.happywifehappylifeapp.data.model.SpouseProfile(
            fullName = "Elena Rivera",
            nicknames = listOf("Babe", "Sunshine"),
            phoneNumber = "555-0194",
            favoriteThings = listOf("Peonies", "Iced matcha")
        )
        val draft = GeneratedMessage(
            recipientName = "Elena Rivera",
            recipientPhone = "555-0194",
            body = "Good morning, Sunshine! Seeing how much heart you put into your product launch milestone reminds me why I admire you so much. Dinner is on me tonight!",
            contextReason = "LinkedIn · Product Launch Milestone + Google Photos · Carmel-by-the-Sea",
            tone = MessageTone.PROUD_SUPPORTIVE
        )
        HomeScreen(
            state = AppStateData(
                profile = sampleProfile,
                messages = listOf(draft)
            ),
            selectedTone = MessageTone.ROMANTIC,
            includePhoto = true,
            activeDraft = draft,
            isBusy = false,
            onSelectTone = {},
            onToggleIncludePhoto = {},
            onGenerateMessage = {},
            onUpdateDraftBody = {},
            onClearDraftPhoto = {},
            onSendViaComposer = {},
            onSendDirectSms = {},
            onSelectMessage = {},
            onDeleteMessage = {},
            onNavigateToProfile = {},
            onNavigateToMemories = {},
            onLoadSampleDemo = {}
        )
    }
}
