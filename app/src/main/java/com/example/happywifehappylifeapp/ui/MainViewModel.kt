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
import com.example.happywifehappylifeapp.data.model.MessageStatus
import com.example.happywifehappylifeapp.data.model.MessageTone
import com.example.happywifehappylifeapp.data.model.SpouseProfile
import com.example.happywifehappylifeapp.data.storage.AppRepository
import com.example.happywifehappylifeapp.domain.AiContextAnalyzer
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

data class WebReaderRequest(
    val source: InsightSource,
    val url: String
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

    private val _webReaderRequest = MutableStateFlow<WebReaderRequest?>(null)
    val webReaderRequest: StateFlow<WebReaderRequest?> = _webReaderRequest.asStateFlow()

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

    fun closeWebReader() {
        _webReaderRequest.value = null
    }

    fun openSocialBrowserReader(source: InsightSource) {
        val profile = appState.value.profile
        val url = when (source) {
            InsightSource.LINKEDIN -> SocialContextAnalyzer.resolveLinkedInUrl(profile)
            else -> SocialContextAnalyzer.resolveFacebookUrl(profile)
        }
        _webReaderRequest.value = WebReaderRequest(source = source, url = url)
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
            _statusBanner.value = UiBanner("Saved ${profile.firstName.ifBlank { "partner" }}'s profile & AI settings!")
        }
    }

    fun testGeminiApiKey(apiKey: String) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val res = AiContextAnalyzer.testGeminiConnection(apiKey)
                res.onSuccess { msg ->
                    _statusBanner.value = UiBanner(msg)
                }.onFailure { err ->
                    _statusBanner.value = UiBanner("Gemini test failed: ${err.localizedMessage}", isError = true)
                }
            } finally {
                _isBusy.value = false
            }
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
                    geminiApiKey = state.settings.geminiApiKey,
                    appContext = appContext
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
                    _activeDraft.value = message.copy(status = MessageStatus.SENT)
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
                    _activeDraft.value = message.copy(status = MessageStatus.SENT)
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

    // --- Photos & AI Vision Analysis ---

    fun importPickedPhotos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val state = appState.value
                val res = PhotoMetadataAnalyzer.analyzePickedPhotos(
                    context = appContext,
                    uris = uris,
                    profile = state.profile,
                    geminiApiKey = state.settings.geminiApiKey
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
                val state = appState.value
                val res = PhotoMetadataAnalyzer.scanDevicePhotosMatchingProfile(
                    context = appContext,
                    profile = state.profile,
                    geminiApiKey = state.settings.geminiApiKey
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
                    context = appContext,
                    accessToken = state.settings.googlePhotosAccessToken,
                    profile = state.profile,
                    geminiApiKey = state.settings.geminiApiKey
                )
                repository.addInsights(res.insights)
                _statusBanner.value = UiBanner(res.statusMessage)
            } finally {
                _isBusy.value = false
            }
        }
    }

    // --- Facebook & LinkedIn Sync, Authenticated Web Reader, & Screenshot OCR/Vision ---

    fun syncFacebook() {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val state = appState.value
                val res = SocialContextAnalyzer.syncFacebook(
                    profile = state.profile,
                    accessToken = state.settings.facebookAccessToken,
                    geminiApiKey = state.settings.geminiApiKey
                )
                repository.addInsights(res.insights)
                if (res.openInteractiveWebReader) {
                    _webReaderRequest.value = WebReaderRequest(
                        source = InsightSource.FACEBOOK,
                        url = res.resolvedUrl ?: SocialContextAnalyzer.resolveFacebookUrl(state.profile)
                    )
                }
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
                    accessToken = state.settings.linkedinAccessToken,
                    geminiApiKey = state.settings.geminiApiKey
                )
                repository.addInsights(res.insights)
                if (res.openInteractiveWebReader) {
                    _webReaderRequest.value = WebReaderRequest(
                        source = InsightSource.LINKEDIN,
                        url = res.resolvedUrl ?: SocialContextAnalyzer.resolveLinkedInUrl(state.profile)
                    )
                }
                _statusBanner.value = UiBanner(res.statusMessage)
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun ingestSharedSocialText(rawText: String, source: InsightSource? = null) {
        if (rawText.isBlank()) return
        _webReaderRequest.value = null
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val state = appState.value
                val insight = SocialContextAnalyzer.analyzeSharedOrCapturedPost(
                    rawText = rawText,
                    explicitSource = source,
                    profile = state.profile,
                    geminiApiKey = state.settings.geminiApiKey
                )
                repository.addInsights(listOf(insight))
                _statusBanner.value = UiBanner("AI analyzed ${insight.source.displayName}: \"${insight.title}\"")
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun importSocialScreenshot(uri: Uri, source: InsightSource) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val state = appState.value
                val insight = SocialContextAnalyzer.analyzeSocialScreenshotUri(
                    context = appContext,
                    uri = uri,
                    source = source,
                    profile = state.profile,
                    geminiApiKey = state.settings.geminiApiKey
                )
                repository.addInsights(listOf(insight))
                _statusBanner.value = UiBanner("AI analyzed ${source.displayName} screenshot: \"${insight.title}\"")
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun addManualInsight(title: String, summary: String, source: InsightSource, location: String?) {
        if (summary.isBlank()) return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val state = appState.value
                val ai = AiContextAnalyzer.analyzeSocialPost(
                    rawText = if (title.isNotBlank()) "$title: $summary" else summary,
                    source = source,
                    profile = state.profile,
                    geminiApiKey = state.settings.geminiApiKey
                )
                val insight = ContextInsight(
                    source = source,
                    title = title.trim().ifBlank { ai.title },
                    summary = ai.summary,
                    dateLabel = "Just added",
                    locationLabel = location?.trim()?.takeIf { it.isNotBlank() },
                    matchedKeywords = ai.tags,
                    aiContextSummary = ai.aiContextSummary,
                    detectedLabels = ai.tags,
                    aiAnalyzedBy = ai.analyzedBy
                )
                repository.addInsights(listOf(insight))
                _statusBanner.value = UiBanner("AI analyzed & saved ${source.displayName} highlight!")
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun reanalyzeInsightWithAi(insight: ContextInsight) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val state = appState.value
                val updated = if (!insight.photoUri.isNullOrBlank()) {
                    PhotoMetadataAnalyzer.reanalyzeExistingPhoto(
                        context = appContext,
                        insight = insight,
                        profile = state.profile,
                        geminiApiKey = state.settings.geminiApiKey
                    )
                } else {
                    val ai = AiContextAnalyzer.analyzeSocialPost(
                        rawText = "${insight.title}. ${insight.summary}",
                        source = insight.source,
                        profile = state.profile,
                        geminiApiKey = state.settings.geminiApiKey
                    )
                    insight.copy(
                        title = ai.title,
                        summary = ai.summary,
                        aiContextSummary = ai.aiContextSummary,
                        detectedLabels = ai.tags,
                        aiAnalyzedBy = ai.analyzedBy
                    )
                }
                repository.updateInsight(updated)
                _statusBanner.value = UiBanner("Re-analyzed with ${updated.aiAnalyzedBy ?: "AI"}!")
            } finally {
                _isBusy.value = false
            }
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
