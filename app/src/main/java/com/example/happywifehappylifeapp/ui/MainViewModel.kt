package com.example.happywifehappylifeapp.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.happywifehappylifeapp.data.connectors.PhotoMetadataAnalyzer
import com.example.happywifehappylifeapp.data.connectors.SocialContextAnalyzer
import com.example.happywifehappylifeapp.data.model.AppStateData
import com.example.happywifehappylifeapp.data.model.ConnectorSettings
import com.example.happywifehappylifeapp.data.model.ContextInsight
import com.example.happywifehappylifeapp.data.model.GeneratedMessage
import com.example.happywifehappylifeapp.data.model.InsightSource
import com.example.happywifehappylifeapp.data.model.MessageSchedule
import com.example.happywifehappylifeapp.data.model.MessageTone
import com.example.happywifehappylifeapp.data.model.SpouseProfile
import com.example.happywifehappylifeapp.data.storage.AppRepository
import com.example.happywifehappylifeapp.domain.MessageGeneratorEngine
import com.example.happywifehappylifeapp.messaging.MessageDispatcher
import com.example.happywifehappylifeapp.worker.NotificationHelper
import com.example.happywifehappylifeapp.worker.ScheduleCoordinator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class UiBanner(
    val message: String,
    val isError: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val repository = AppRepository.getInstance(appContext)

    val appState: StateFlow<AppStateData> = repository.state
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppStateData())

    private val _selectedTone = MutableStateFlow(MessageTone.ROMANTIC)
    val selectedTone: StateFlow<MessageTone> = _selectedTone.asStateFlow()

    private val _includePhoto = MutableStateFlow(true)
    val includePhoto: StateFlow<Boolean> = _includePhoto.asStateFlow()

    private val _activeDraft = MutableStateFlow<GeneratedMessage?>(null)
    val activeDraft: StateFlow<GeneratedMessage?> = _activeDraft.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _statusBanner = MutableStateFlow<UiBanner?>(null)
    val statusBanner: StateFlow<UiBanner?> = _statusBanner.asStateFlow()

    init {
        NotificationHelper.ensureChannel(appContext)
        viewModelScope.launch {
            val loaded = repository.reloadFromDisk()
            _selectedTone.value = loaded.profile.preferredTone
            ScheduleCoordinator.syncAllSchedules(appContext, loaded.schedules)
        }
    }

    fun dismissBanner() {
        _statusBanner.value = null
    }

    fun refreshFromDisk(highlightMessageId: String? = null) {
        viewModelScope.launch {
            val loaded = repository.reloadFromDisk()
            if (highlightMessageId != null) {
                loaded.messages.firstOrNull { it.id == highlightMessageId }?.let {
                    _activeDraft.value = it
                }
            }
        }
    }

    fun setTone(tone: MessageTone) {
        _selectedTone.value = tone
    }

    fun setIncludePhoto(include: Boolean) {
        _includePhoto.value = include
    }

    fun selectMessageAsDraft(message: GeneratedMessage) {
        _activeDraft.value = message
    }

    fun updateDraftBody(newBody: String) {
        val current = _activeDraft.value ?: return
        val updated = current.copy(body = newBody)
        _activeDraft.value = updated
        viewModelScope.launch {
            repository.updateMessage(updated)
        }
    }

    fun clearDraftPhoto() {
        val current = _activeDraft.value ?: return
        val updated = current.copy(attachedPhotoUri = null)
        _activeDraft.value = updated
        viewModelScope.launch {
            repository.updateMessage(updated)
        }
    }

    fun saveProfileAndSettings(profile: SpouseProfile, settings: ConnectorSettings) {
        viewModelScope.launch {
            repository.saveProfile(profile)
            repository.saveSettings(settings)
            _selectedTone.value = profile.preferredTone
            _statusBanner.value = UiBanner("Saved ${profile.firstName.ifBlank { "partner" }}'s profile & integrations!")
        }
    }

    fun loadSampleDemo() {
        viewModelScope.launch {
            repository.loadSampleDemoData()
            val updated = repository.state.value
            ScheduleCoordinator.syncAllSchedules(appContext, updated.schedules)
            _statusBanner.value = UiBanner("Loaded sample profile & Facebook, LinkedIn, and Photo memories!")
            generateCustomMessage()
        }
    }

    fun generateCustomMessage(preferredSource: InsightSource? = null) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val state = repository.state.value
                val message = MessageGeneratorEngine.generateMessage(
                    profile = state.profile,
                    insights = state.insights,
                    tone = _selectedTone.value,
                    includeMatchedPhoto = _includePhoto.value,
                    preferredSource = preferredSource,
                    previousMessages = state.messages,
                    geminiApiKey = state.settings.geminiApiKey
                )
                repository.addMessage(message)
                repository.markInsightsUsed(message.linkedInsightIds)
                _activeDraft.value = message
            } catch (e: Exception) {
                _statusBanner.value = UiBanner("Could not craft message: ${e.localizedMessage}", isError = true)
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun sendDraftViaComposer(message: GeneratedMessage) {
        viewModelScope.launch {
            val phone = appState.value.profile.phoneNumber.ifBlank { message.recipientPhone }
            val result = MessageDispatcher.openSmsOrMmsComposer(
                context = appContext,
                phoneNumber = phone,
                body = message.body,
                photoUriString = message.attachedPhotoUri
            )
            result.onSuccess { info ->
                repository.markMessageSent(message.id)
                if (_activeDraft.value?.id == message.id) {
                    _activeDraft.value = message.copy(status = com.example.happywifehappylifeapp.data.model.MessageStatus.SENT)
                }
                _statusBanner.value = UiBanner(info)
            }.onFailure { err ->
                _statusBanner.value = UiBanner("Couldn't open messaging app: ${err.localizedMessage}", isError = true)
            }
        }
    }

    fun sendDraftDirectSms(message: GeneratedMessage) {
        viewModelScope.launch {
            val phone = appState.value.profile.phoneNumber.ifBlank { message.recipientPhone }
            val result = MessageDispatcher.sendDirectSms(
                context = appContext,
                phoneNumber = phone,
                body = message.body
            )
            result.onSuccess { info ->
                repository.markMessageSent(message.id)
                if (_activeDraft.value?.id == message.id) {
                    _activeDraft.value = message.copy(status = com.example.happywifehappylifeapp.data.model.MessageStatus.SENT)
                }
                _statusBanner.value = UiBanner(info)
            }.onFailure { err ->
                _statusBanner.value = UiBanner(err.localizedMessage ?: "SMS send failed.", isError = true)
            }
        }
    }

    fun deleteMessage(messageId: String) {
        viewModelScope.launch {
            if (_activeDraft.value?.id == messageId) {
                _activeDraft.value = null
            }
            repository.deleteMessage(messageId)
        }
    }

    // --- Photos & Metadata Analysis ---

    fun importPickedPhotos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val res = PhotoMetadataAnalyzer.analyzePickedPhotos(
                    context = appContext,
                    uris = uris,
                    profile = appState.value.profile
                )
                repository.addInsights(res.insights)
                _statusBanner.value = UiBanner(res.statusMessage)
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun scanDevicePhotos() {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val res = PhotoMetadataAnalyzer.scanDevicePhotosMatchingProfile(
                    context = appContext,
                    profile = appState.value.profile
                )
                repository.addInsights(res.insights)
                _statusBanner.value = UiBanner(res.statusMessage, isError = res.insights.isEmpty() && res.scannedCount == 0)
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun syncGooglePhotosCloud() {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val state = appState.value
                val res = PhotoMetadataAnalyzer.syncGooglePhotosCloudApi(
                    accessToken = state.settings.googlePhotosAccessToken,
                    profile = state.profile
                )
                repository.addInsights(res.insights)
                _statusBanner.value = UiBanner(res.statusMessage)
            } finally {
                _isBusy.value = false
            }
        }
    }

    // --- Facebook & LinkedIn Sync + Share Ingestion ---

    fun syncFacebook() {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val state = appState.value
                val res = SocialContextAnalyzer.syncFacebook(
                    profile = state.profile,
                    accessToken = state.settings.facebookAccessToken
                )
                repository.addInsights(res.insights)
                _statusBanner.value = UiBanner(res.statusMessage)
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun syncLinkedIn() {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val state = appState.value
                val res = SocialContextAnalyzer.syncLinkedIn(
                    profile = state.profile,
                    accessToken = state.settings.linkedinAccessToken
                )
                repository.addInsights(res.insights)
                _statusBanner.value = UiBanner(res.statusMessage)
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun ingestSharedSocialText(rawText: String, source: InsightSource? = null) {
        if (rawText.isBlank()) return
        viewModelScope.launch {
            val insight = SocialContextAnalyzer.analyzeSharedPost(
                rawText = rawText,
                explicitSource = source,
                profile = appState.value.profile
            )
            repository.addInsights(listOf(insight))
            _statusBanner.value = UiBanner("Saved ${insight.source.displayName} context: \"${insight.title}\"")
        }
    }

    fun addManualInsight(title: String, summary: String, source: InsightSource, location: String?) {
        if (summary.isBlank()) return
        viewModelScope.launch {
            val profile = appState.value.profile
            val insight = ContextInsight(
                source = source,
                title = title.ifBlank { "${source.displayName} Highlight" },
                summary = summary.trim(),
                dateLabel = "Just added",
                locationLabel = location?.trim()?.takeIf { it.isNotBlank() },
                matchedKeywords = (profile.matchKeywords().filter {
                    "$title $summary".lowercase().contains(it)
                } + source.displayName.lowercase()).distinct()
            )
            repository.addInsights(listOf(insight))
            _statusBanner.value = UiBanner("Added ${source.displayName} highlight to memory bank.")
        }
    }

    fun togglePinInsight(insightId: String) {
        viewModelScope.launch { repository.togglePinInsight(insightId) }
    }

    fun deleteInsight(insightId: String) {
        viewModelScope.launch { repository.deleteInsight(insightId) }
    }

    // --- Schedules ---

    fun upsertSchedule(schedule: MessageSchedule) {
        viewModelScope.launch {
            repository.upsertSchedule(schedule)
            ScheduleCoordinator.scheduleNextOccurrence(appContext, schedule)
            _statusBanner.value = UiBanner("Saved schedule '${schedule.title}'.")
        }
    }

    fun toggleScheduleEnabled(schedule: MessageSchedule) {
        val toggled = schedule.copy(isEnabled = !schedule.isEnabled)
        viewModelScope.launch {
            repository.upsertSchedule(toggled)
            ScheduleCoordinator.scheduleNextOccurrence(appContext, toggled)
        }
    }

    fun deleteSchedule(scheduleId: String) {
        viewModelScope.launch {
            repository.deleteSchedule(scheduleId)
            ScheduleCoordinator.cancelSchedule(appContext, scheduleId)
            _statusBanner.value = UiBanner("Schedule removed.")
        }
    }

    fun triggerScheduleTestNow(schedule: MessageSchedule) {
        ScheduleCoordinator.triggerScheduleImmediately(appContext, schedule.id)
        _statusBanner.value = UiBanner("Running '${schedule.title}' now — check your notification or recent messages in a moment!")
    }
}
