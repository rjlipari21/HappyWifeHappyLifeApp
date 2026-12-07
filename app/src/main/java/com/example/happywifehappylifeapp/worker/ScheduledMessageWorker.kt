package com.example.happywifehappylifeapp.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.happywifehappylifeapp.data.model.DeliveryMode
import com.example.happywifehappylifeapp.data.model.MessageStatus
import com.example.happywifehappylifeapp.data.storage.AppRepository
import com.example.happywifehappylifeapp.domain.MessageGeneratorEngine
import com.example.happywifehappylifeapp.messaging.MessageDispatcher

class ScheduledMessageWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val scheduleId = inputData.getString(KEY_SCHEDULE_ID) ?: return Result.failure()
        val isTestRun = inputData.getBoolean(KEY_IS_TEST_RUN, false)

        val repository = AppRepository.getInstance(applicationContext)
        val state = repository.reloadFromDisk()
        val schedule = state.schedules.firstOrNull { it.id == scheduleId } ?: return Result.success()

        if (!schedule.isEnabled && !isTestRun) {
            return Result.success()
        }

        val generated = MessageGeneratorEngine.generateMessage(
            profile = state.profile,
            insights = state.insights,
            tone = schedule.tone,
            includeMatchedPhoto = schedule.includeMatchedPhoto,
            preferredSource = schedule.preferredSource,
            previousMessages = state.messages,
            scheduleId = schedule.id,
            geminiApiKey = state.settings.geminiApiKey,
            appContext = applicationContext
        )

        var finalMessage = generated
        var wasAutoSent = false

        if (schedule.deliveryMode == DeliveryMode.AUTO_SEND_SMS &&
            generated.attachedPhotoUri == null &&
            state.profile.phoneNumber.isNotBlank()
        ) {
            val sendResult = MessageDispatcher.sendDirectSms(
                context = applicationContext,
                phoneNumber = state.profile.phoneNumber,
                body = generated.body
            )
            if (sendResult.isSuccess) {
                wasAutoSent = true
                finalMessage = generated.copy(
                    status = MessageStatus.SENT,
                    sentAtMillis = System.currentTimeMillis()
                )
            }
        }

        repository.addMessage(finalMessage)
        repository.markInsightsUsed(finalMessage.linkedInsightIds)
        repository.markScheduleTriggered(schedule.id)

        NotificationHelper.showScheduledMessageNotification(
            context = applicationContext,
            title = schedule.title,
            message = finalMessage,
            wasAutoSent = wasAutoSent
        )

        // Reschedule the next weekly occurrence unless this was just a manual test trigger
        if (!isTestRun) {
            ScheduleCoordinator.scheduleNextOccurrence(applicationContext, schedule)
        }

        return Result.success()
    }

    companion object {
        const val KEY_SCHEDULE_ID = "schedule_id"
        const val KEY_IS_TEST_RUN = "is_test_run"
    }
}
