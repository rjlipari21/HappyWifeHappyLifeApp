package com.example.happywifehappylifeapp.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.happywifehappylifeapp.data.model.AppStateData
import com.example.happywifehappylifeapp.data.model.DeliveryMode
import com.example.happywifehappylifeapp.data.model.InsightSource
import com.example.happywifehappylifeapp.data.model.MessageSchedule
import com.example.happywifehappylifeapp.data.model.MessageTone
import com.example.happywifehappylifeapp.worker.ScheduleCoordinator

private val DAY_LABELS = listOf(
    1 to "M",
    2 to "T",
    3 to "W",
    4 to "T",
    5 to "F",
    6 to "S",
    7 to "S"
)

@Composable
fun ScheduleScreen(
    state: AppStateData,
    hasNotificationPermission: Boolean,
    hasSmsPermission: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onRequestSmsPermission: () -> Unit,
    onToggleSchedule: (MessageSchedule) -> Unit,
    onUpsertSchedule: (MessageSchedule) -> Unit,
    onDeleteSchedule: (String) -> Unit,
    onTriggerTestNow: (MessageSchedule) -> Unit
) {
    var editingSchedule by remember { mutableStateOf<MessageSchedule?>(null) }
    var showEditor by remember { mutableStateOf(false) }

    val activeCount = state.schedules.count { it.isEnabled }
    val nextSummary = ScheduleCoordinator.formatNextTriggerSummary(state.schedules)

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Message Schedule", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        text = "$activeCount active routine${if (activeCount == 1) "" else "s"} · Next: $nextSummary",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (!hasNotificationPermission) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                Icons.Default.NotificationsActive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Enable Schedule Notifications",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                Text(
                                    text = "Required so we can notify you when a custom message is ready to send.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                            Button(onClick = onRequestNotificationPermission) {
                                Text("Enable")
                            }
                        }
                    }
                }
            }

            items(state.schedules, key = { it.id }) { schedule ->
                ScheduleCard(
                    schedule = schedule,
                    onToggle = { onToggleSchedule(schedule) },
                    onEdit = {
                        editingSchedule = schedule
                        showEditor = true
                    },
                    onDelete = { onDeleteSchedule(schedule.id) },
                    onTestNow = { onTriggerTestNow(schedule) }
                )
            }
        }

        FloatingActionButton(
            onClick = {
                editingSchedule = null
                showEditor = true
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        ) {
            Icon(Icons.Default.Add, contentDescription = "Add schedule")
        }
    }

    if (showEditor) {
        ScheduleEditorDialog(
            existing = editingSchedule,
            hasSmsPermission = hasSmsPermission,
            onRequestSmsPermission = onRequestSmsPermission,
            onDismiss = { showEditor = false },
            onSave = { saved ->
                onUpsertSchedule(saved)
                showEditor = false
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduleCard(
    schedule: MessageSchedule,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onTestNow: () -> Unit
) {
    ElevatedCard(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = schedule.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Default.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = ScheduleCoordinator.formatTime(schedule.hour, schedule.minute),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Switch(checked = schedule.isEnabled, onCheckedChange = { onToggle() })
            }

            // Day of week badges
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DAY_LABELS.forEach { (isoDay, label) ->
                    val active = isoDay in schedule.daysOfWeek
                    Surface(
                        shape = CircleShape,
                        color = if (active) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (active) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AssistChip(onClick = onEdit, label = { Text(schedule.tone.displayName) })
                AssistChip(
                    onClick = onEdit,
                    label = { Text(schedule.preferredSource?.displayName ?: "Smart Context Mix") }
                )
                AssistChip(
                    onClick = onEdit,
                    label = { Text(schedule.deliveryMode.displayName) }
                )
                if (schedule.includeMatchedPhoto) {
                    AssistChip(
                        onClick = onEdit,
                        leadingIcon = {
                            Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(14.dp))
                        },
                        label = { Text("With Photo") }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = onTestNow,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Test Now")
                }

                Row {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit schedule")
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Delete schedule")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduleEditorDialog(
    existing: MessageSchedule?,
    hasSmsPermission: Boolean,
    onRequestSmsPermission: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (MessageSchedule) -> Unit
) {
    var title by remember { mutableStateOf(existing?.title ?: "Sweet Check-In") }
    var hour by remember { mutableIntStateOf(existing?.hour ?: 9) }
    var minute by remember { mutableIntStateOf(existing?.minute ?: 0) }
    var days by remember { mutableStateOf(existing?.daysOfWeek ?: setOf(1, 3, 5)) }
    var tone by remember { mutableStateOf(existing?.tone ?: MessageTone.ROMANTIC) }
    var preferredSource by remember { mutableStateOf(existing?.preferredSource) }
    var includePhoto by remember { mutableStateOf(existing?.includeMatchedPhoto ?: false) }
    var deliveryMode by remember { mutableStateOf(existing?.deliveryMode ?: DeliveryMode.NOTIFY_AND_CONFIRM) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "New Message Schedule" else "Edit Schedule") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Schedule Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Time stepper
                Text("Delivery Time: ${ScheduleCoordinator.formatTime(hour, minute)}", style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { hour = (hour + 23) % 24 },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(4.dp)
                    ) { Text("-1 hr") }
                    OutlinedButton(
                        onClick = { hour = (hour + 1) % 24 },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(4.dp)
                    ) { Text("+1 hr") }
                    OutlinedButton(
                        onClick = { minute = (minute + 45) % 60 },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(4.dp)
                    ) { Text("-15m") }
                    OutlinedButton(
                        onClick = { minute = (minute + 15) % 60 },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(4.dp)
                    ) { Text("+15m") }
                }

                Text("Days of Week", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DAY_LABELS.forEach { (isoDay, label) ->
                        FilterChip(
                            selected = isoDay in days,
                            onClick = {
                                days = if (isoDay in days) days - isoDay else days + isoDay
                            },
                            label = { Text(label) }
                        )
                    }
                }

                Text("Tone", style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    MessageTone.entries.forEach { t ->
                        FilterChip(
                            selected = tone == t,
                            onClick = { tone = t },
                            label = { Text(t.displayName) }
                        )
                    }
                }

                Text("Preferred Context Source", style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = preferredSource == null,
                        onClick = { preferredSource = null },
                        label = { Text("Auto Mix") }
                    )
                    listOf(InsightSource.GOOGLE_PHOTOS, InsightSource.FACEBOOK, InsightSource.LINKEDIN).forEach { src ->
                        FilterChip(
                            selected = preferredSource == src,
                            onClick = { preferredSource = src },
                            label = { Text(src.displayName) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Attach matched photo memory", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = includePhoto, onCheckedChange = { includePhoto = it })
                }

                Text("Delivery Mode", style = MaterialTheme.typography.titleSmall)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    DeliveryMode.entries.forEach { mode ->
                        FilterChip(
                            selected = deliveryMode == mode,
                            onClick = {
                                deliveryMode = mode
                                if (mode == DeliveryMode.AUTO_SEND_SMS && !hasSmsPermission) {
                                    onRequestSmsPermission()
                                }
                            },
                            label = { Text(mode.displayName) }
                        )
                    }
                }
                Text(
                    text = deliveryMode.subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val result = (existing ?: MessageSchedule(
                        title = title.trim().ifBlank { "Sweet Message" },
                        hour = hour,
                        minute = minute,
                        daysOfWeek = days
                    )).copy(
                        title = title.trim().ifBlank { "Sweet Message" },
                        hour = hour,
                        minute = minute,
                        daysOfWeek = days.ifEmpty { setOf(1, 3, 5) },
                        tone = tone,
                        preferredSource = preferredSource,
                        includeMatchedPhoto = includePhoto,
                        deliveryMode = deliveryMode
                    )
                    onSave(result)
                },
                enabled = days.isNotEmpty()
            ) {
                Text("Save Schedule")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
