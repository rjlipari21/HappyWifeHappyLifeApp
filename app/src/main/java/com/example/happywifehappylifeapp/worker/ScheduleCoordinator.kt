package com.example.happywifehappylifeapp.worker

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.happywifehappylifeapp.data.model.MessageSchedule
import java.time.Duration
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit

object ScheduleCoordinator {

    private fun workName(scheduleId: String) = "sweet_schedule_$scheduleId"

    fun syncAllSchedules(context: Context, schedules: List<MessageSchedule>) {
        schedules.forEach { schedule ->
            if (schedule.isEnabled && schedule.daysOfWeek.isNotEmpty()) {
                scheduleNextOccurrence(context, schedule)
            } else {
                cancelSchedule(context, schedule.id)
            }
        }
    }

    fun scheduleNextOccurrence(context: Context, schedule: MessageSchedule) {
        if (!schedule.isEnabled || schedule.daysOfWeek.isEmpty()) {
            cancelSchedule(context, schedule.id)
            return
        }

        val nextTime = computeNextTriggerDateTime(schedule) ?: return
        val delayMillis = Duration.between(ZonedDateTime.now(), nextTime).toMillis().coerceAtLeast(5_000L)

        val request = OneTimeWorkRequestBuilder<ScheduledMessageWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(ScheduledMessageWorker.KEY_SCHEDULE_ID to schedule.id))
            .addTag("sweet_schedule")
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            workName(schedule.id),
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun triggerScheduleImmediately(context: Context, scheduleId: String) {
        val request = OneTimeWorkRequestBuilder<ScheduledMessageWorker>()
            .setInputData(
                workDataOf(
                    ScheduledMessageWorker.KEY_SCHEDULE_ID to scheduleId,
                    ScheduledMessageWorker.KEY_IS_TEST_RUN to true
                )
            )
            .build()
        WorkManager.getInstance(context).enqueue(request)
    }

    fun cancelSchedule(context: Context, scheduleId: String) {
        WorkManager.getInstance(context).cancelUniqueWork(workName(scheduleId))
    }

    fun computeNextTriggerDateTime(
        schedule: MessageSchedule,
        now: ZonedDateTime = ZonedDateTime.now()
    ): ZonedDateTime? {
        if (schedule.daysOfWeek.isEmpty()) return null
        for (offsetDays in 0L..7L) {
            val candidateDay = now.plusDays(offsetDays)
            val isoDay = candidateDay.dayOfWeek.value
            if (isoDay in schedule.daysOfWeek) {
                val candidate = candidateDay
                    .withHour(schedule.hour.coerceIn(0, 23))
                    .withMinute(schedule.minute.coerceIn(0, 59))
                    .withSecond(0)
                    .withNano(0)
                if (candidate.isAfter(now.plusSeconds(15))) {
                    return candidate
                }
            }
        }
        return null
    }

    fun formatNextTriggerSummary(schedules: List<MessageSchedule>): String {
        val nextPair = schedules
            .filter { it.isEnabled }
            .mapNotNull { schedule ->
                computeNextTriggerDateTime(schedule)?.let { schedule to it }
            }
            .minByOrNull { it.second }
            ?: return "No active schedules"

        val fmt = DateTimeFormatter.ofPattern("EEE 'at' h:mm a", Locale.getDefault())
        return "${nextPair.first.title} · ${nextPair.second.format(fmt)}"
    }

    fun formatTime(hour: Int, minute: Int): String {
        val h12 = when {
            hour == 0 -> 12
            hour > 12 -> hour - 12
            else -> hour
        }
        val amPm = if (hour < 12) "AM" else "PM"
        return String.format(Locale.getDefault(), "%d:%02d %s", h12, minute, amPm)
    }
}
