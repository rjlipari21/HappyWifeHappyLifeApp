package com.example.happywifehappylifeapp.data.storage

import android.content.Context
import com.example.happywifehappylifeapp.data.model.AppStateData
import com.example.happywifehappylifeapp.data.model.ConnectorSettings
import com.example.happywifehappylifeapp.data.model.ContextInsight
import com.example.happywifehappylifeapp.data.model.GeneratedMessage
import com.example.happywifehappylifeapp.data.model.InsightSource
import com.example.happywifehappylifeapp.data.model.LoveLanguage
import com.example.happywifehappylifeapp.data.model.MessageSchedule
import com.example.happywifehappylifeapp.data.model.MessageStatus
import com.example.happywifehappylifeapp.data.model.MessageTone
import com.example.happywifehappylifeapp.data.model.SpouseProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

class AppRepository private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val stateFile = File(appContext.filesDir, "happy_wife_state.json")
    private val mutex = Mutex()

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _state = MutableStateFlow(loadFromDiskSync())
    val state: StateFlow<AppStateData> = _state.asStateFlow()

    private fun loadFromDiskSync(): AppStateData {
        return try {
            if (stateFile.exists()) {
                val raw = stateFile.readText()
                if (raw.isNotBlank()) {
                    json.decodeFromString<AppStateData>(raw)
                } else {
                    AppStateData()
                }
            } else {
                AppStateData()
            }
        } catch (_: Exception) {
            AppStateData()
        }
    }

    suspend fun reloadFromDisk(): AppStateData = mutex.withLock {
        val loaded = withContext(Dispatchers.IO) { loadFromDiskSync() }
        _state.value = loaded
        loaded
    }

    private suspend fun updateState(transform: (AppStateData) -> AppStateData): AppStateData =
        mutex.withLock {
            val latest = withContext(Dispatchers.IO) { loadFromDiskSync() }
            val updated = transform(latest)
            withContext(Dispatchers.IO) {
                val tmp = File(appContext.filesDir, "happy_wife_state.json.tmp")
                tmp.writeText(json.encodeToString(AppStateData.serializer(), updated))
                tmp.renameTo(stateFile)
            }
            _state.value = updated
            updated
        }

    suspend fun saveProfile(profile: SpouseProfile) {
        updateState { it.copy(profile = profile) }
    }

    suspend fun saveSettings(settings: ConnectorSettings) {
        updateState { it.copy(settings = settings) }
    }

    suspend fun addInsights(newInsights: List<ContextInsight>) {
        if (newInsights.isEmpty()) return
        updateState { current ->
            val existingKeys = current.insights.map {
                "${it.source.name}|${it.title.lowercase()}|${it.photoUri.orEmpty()}"
            }.toSet()
            val deduped = newInsights.filter { candidate ->
                val key = "${candidate.source.name}|${candidate.title.lowercase()}|${candidate.photoUri.orEmpty()}"
                key !in existingKeys
            }
            current.copy(insights = deduped + current.insights)
        }
    }

    suspend fun deleteInsight(insightId: String) {
        updateState { current ->
            current.copy(insights = current.insights.filterNot { it.id == insightId })
        }
    }

    suspend fun updateInsight(updatedInsight: ContextInsight) {
        updateState { current ->
            current.copy(
                insights = current.insights.map { if (it.id == updatedInsight.id) updatedInsight else it }
            )
        }
    }

    suspend fun togglePinInsight(insightId: String) {
        updateState { current ->
            current.copy(
                insights = current.insights.map { insight ->
                    if (insight.id == insightId) insight.copy(isPinned = !insight.isPinned) else insight
                }
            )
        }
    }

    suspend fun markInsightsUsed(insightIds: List<String>) {
        if (insightIds.isEmpty()) return
        val idSet = insightIds.toSet()
        updateState { current ->
            current.copy(
                insights = current.insights.map { insight ->
                    if (insight.id in idSet) insight.copy(usedCount = insight.usedCount + 1) else insight
                }
            )
        }
    }

    suspend fun upsertSchedule(schedule: MessageSchedule) {
        updateState { current ->
            val exists = current.schedules.any { it.id == schedule.id }
            val updatedList = if (exists) {
                current.schedules.map { if (it.id == schedule.id) schedule else it }
            } else {
                current.schedules + schedule
            }
            current.copy(schedules = updatedList)
        }
    }

    suspend fun deleteSchedule(scheduleId: String) {
        updateState { current ->
            current.copy(schedules = current.schedules.filterNot { it.id == scheduleId })
        }
    }

    suspend fun markScheduleTriggered(scheduleId: String, timestampMillis: Long = System.currentTimeMillis()) {
        updateState { current ->
            current.copy(
                schedules = current.schedules.map {
                    if (it.id == scheduleId) it.copy(lastTriggeredMillis = timestampMillis) else it
                }
            )
        }
    }

    suspend fun addMessage(message: GeneratedMessage) {
        updateState { current ->
            current.copy(messages = (listOf(message) + current.messages).take(100))
        }
    }

    suspend fun updateMessage(message: GeneratedMessage) {
        updateState { current ->
            current.copy(
                messages = current.messages.map { if (it.id == message.id) message else it }
            )
        }
    }

    suspend fun markMessageSent(messageId: String) {
        updateState { current ->
            current.copy(
                messages = current.messages.map {
                    if (it.id == messageId) {
                        it.copy(status = MessageStatus.SENT, sentAtMillis = System.currentTimeMillis())
                    } else {
                        it
                    }
                }
            )
        }
    }

    suspend fun deleteMessage(messageId: String) {
        updateState { current ->
            current.copy(messages = current.messages.filterNot { it.id == messageId })
        }
    }

    suspend fun loadSampleDemoData() {
        updateState { current ->
            val demoProfile = if (current.profile.isConfigured) {
                current.profile
            } else {
                SpouseProfile(
                    fullName = "Elena Rivera",
                    nicknames = listOf("Babe", "Love", "Sunshine"),
                    phoneNumber = "555-0194",
                    birthday = "05/18",
                    anniversaryDate = "09/24",
                    loveLanguage = LoveLanguage.WORDS_OF_AFFIRMATION,
                    favoriteThings = listOf("Iced oat matcha", "Peonies", "Sunset beach walks", "Thai basil noodles"),
                    insideJokesAndNotes = "Still laughs about our rainy picnic in Carmel where we ate tacos in the car.",
                    facebookProfileUrl = "https://www.facebook.com/elena.rivera",
                    linkedinProfileUrl = "https://www.linkedin.com/in/elena-rivera",
                    googlePhotosAlbumKeyword = "Elena",
                    preferredTone = MessageTone.ROMANTIC
                )
            }

            val name = demoProfile.firstName.ifBlank { "Elena" }
            val demoInsights = listOf(
                ContextInsight(
                    source = InsightSource.LINKEDIN,
                    title = "Product Launch Milestone",
                    summary = "$name shared an update celebrating leading her team's Q4 product launch after weeks of late nights.",
                    dateLabel = "2 days ago",
                    matchedKeywords = listOf(name.lowercase(), "linkedin"),
                    isPinned = true
                ),
                ContextInsight(
                    source = InsightSource.FACEBOOK,
                    title = "Weekend Farmers Market & Fresh Peonies",
                    summary = "Posted photos of fresh pink peonies and homemade sourdough from the Saturday farmers market.",
                    dateLabel = "5 days ago",
                    locationLabel = "Downtown Farmers Market",
                    matchedKeywords = listOf(name.lowercase(), "peonies")
                ),
                ContextInsight(
                    source = InsightSource.GOOGLE_PHOTOS,
                    title = "Coastal Sunset Walk",
                    summary = "Matched photo metadata tagged '$name' from a golden-hour walk along the coast.",
                    dateLabel = "Oct 14, 2024",
                    locationLabel = "Carmel-by-the-Sea, CA",
                    matchedKeywords = listOf(name.lowercase(), "sunset")
                ),
                ContextInsight(
                    source = InsightSource.FACEBOOK,
                    title = "Dreaming of an Autumn Cabin Trip",
                    summary = "Commented on a travel post saying she's craving crisp mountain air, fireplaces, and a quiet weekend getaway.",
                    dateLabel = "1 week ago",
                    matchedKeywords = listOf(name.lowercase(), "travel")
                )
            )

            val existingTitles = current.insights.map { it.title.lowercase() }.toSet()
            val mergedInsights = demoInsights.filter { it.title.lowercase() !in existingTitles } + current.insights

            current.copy(
                profile = demoProfile,
                insights = mergedInsights
            )
        }
    }

    companion object {
        @Volatile
        private var INSTANCE: AppRepository? = null

        fun getInstance(context: Context): AppRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AppRepository(context).also { INSTANCE = it }
            }
        }
    }
}
