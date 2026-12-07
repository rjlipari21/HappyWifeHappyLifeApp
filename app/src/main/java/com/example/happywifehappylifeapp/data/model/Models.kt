package com.example.happywifehappylifeapp.data.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class LoveLanguage(val displayName: String, val hint: String) {
    WORDS_OF_AFFIRMATION("Words of Affirmation", "Compliments, gratitude, and heartfelt validation"),
    QUALITY_TIME("Quality Time", "Planning dates, walks, and undivided attention"),
    ACTS_OF_SERVICE("Acts of Service", "Offering help, handling chores, easing her day"),
    RECEIVING_GIFTS("Thoughtful Surprises", "Small treats, favorite flowers, or surprise coffee"),
    PHYSICAL_TOUCH("Warmth & Closeness", "Hugs, cuddles, and missing her touch")
}

@Serializable
enum class MessageTone(val displayName: String, val description: String) {
    ROMANTIC("Romantic", "Deeply affectionate and loving"),
    PLAYFUL("Playful", "Lighthearted, flirty, and fun"),
    PROUD_SUPPORTIVE("Proud & Supportive", "Encouraging her goals & work wins"),
    NOSTALGIC_MEMORY("Throwback Memory", "Reminiscing over shared photos & moments"),
    THOUGHTFUL_EVERYDAY("Sweet Everyday", "Warm check-ins and appreciation")
}

@Serializable
enum class InsightSource(val displayName: String) {
    FACEBOOK("Facebook"),
    LINKEDIN("LinkedIn"),
    GOOGLE_PHOTOS("Google Photos"),
    MANUAL_NOTE("Personal Note")
}

@Serializable
enum class DeliveryMode(val displayName: String, val subtitle: String) {
    NOTIFY_AND_CONFIRM(
        "Review Notification",
        "Notifies you with the crafted message & photo to send in one tap"
    ),
    AUTO_SEND_SMS(
        "Auto-Send SMS",
        "Sends SMS text automatically at scheduled time (requires SMS permission)"
    )
}

@Serializable
enum class MessageStatus {
    DRAFT,
    SCHEDULED_READY,
    SENT,
    DISMISSED
}

@Serializable
data class SpouseProfile(
    val fullName: String = "",
    val nicknames: List<String> = listOf("Babe", "My Love"),
    val phoneNumber: String = "",
    val birthday: String = "",
    val anniversaryDate: String = "",
    val loveLanguage: LoveLanguage = LoveLanguage.WORDS_OF_AFFIRMATION,
    val favoriteThings: List<String> = emptyList(),
    val insideJokesAndNotes: String = "",
    val facebookProfileUrl: String = "",
    val linkedinProfileUrl: String = "",
    val googlePhotosAlbumKeyword: String = "",
    val preferredTone: MessageTone = MessageTone.ROMANTIC
) {
    val firstName: String
        get() = fullName.trim().split(" ").firstOrNull().orEmpty()

    val isConfigured: Boolean
        get() = fullName.isNotBlank()

    fun matchKeywords(): List<String> {
        val raw = buildList {
            if (fullName.isNotBlank()) add(fullName.trim())
            if (firstName.length >= 2) add(firstName)
            addAll(nicknames.filter { it.trim().length >= 3 })
            if (googlePhotosAlbumKeyword.isNotBlank()) {
                addAll(googlePhotosAlbumKeyword.split(",").map { it.trim() }.filter { it.length >= 2 })
            }
        }
        return raw.map { it.lowercase() }.distinct()
    }
}

@Serializable
data class ConnectorSettings(
    val facebookAccessToken: String = "",
    val linkedinAccessToken: String = "",
    val googlePhotosAccessToken: String = "",
    val geminiApiKey: String = "",
    val defaultDeliveryMode: DeliveryMode = DeliveryMode.NOTIFY_AND_CONFIRM
)

@Serializable
data class ContextInsight(
    val id: String = UUID.randomUUID().toString(),
    val source: InsightSource,
    val title: String,
    val summary: String,
    val dateLabel: String = "",
    val locationLabel: String? = null,
    val matchedKeywords: List<String> = emptyList(),
    val photoUri: String? = null,
    val timestampMillis: Long = System.currentTimeMillis(),
    val isPinned: Boolean = false,
    val usedCount: Int = 0,
    val aiContextSummary: String? = null,
    val detectedLabels: List<String> = emptyList(),
    val aiAnalyzedBy: String? = null
)

@Serializable
data class MessageSchedule(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val hour: Int,
    val minute: Int,
    /** ISO-8601 day-of-week values: 1 (Mon) .. 7 (Sun) */
    val daysOfWeek: Set<Int>,
    val tone: MessageTone = MessageTone.THOUGHTFUL_EVERYDAY,
    val includeMatchedPhoto: Boolean = false,
    val preferredSource: InsightSource? = null,
    val isEnabled: Boolean = true,
    val deliveryMode: DeliveryMode = DeliveryMode.NOTIFY_AND_CONFIRM,
    val lastTriggeredMillis: Long? = null
)

@Serializable
data class GeneratedMessage(
    val id: String = UUID.randomUUID().toString(),
    val scheduleId: String? = null,
    val recipientName: String,
    val recipientPhone: String,
    val body: String,
    val contextReason: String,
    val attachedPhotoUri: String? = null,
    val linkedInsightIds: List<String> = emptyList(),
    val tone: MessageTone = MessageTone.ROMANTIC,
    val status: MessageStatus = MessageStatus.DRAFT,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val sentAtMillis: Long? = null,
    val aiInsightUsed: String? = null,
    val generatedBy: String = "On-Device Context Engine"
)

@Serializable
data class AppStateData(
    val profile: SpouseProfile = SpouseProfile(),
    val settings: ConnectorSettings = ConnectorSettings(),
    val insights: List<ContextInsight> = emptyList(),
    val schedules: List<MessageSchedule> = defaultSchedules(),
    val messages: List<GeneratedMessage> = emptyList()
)

fun defaultSchedules(): List<MessageSchedule> = listOf(
    MessageSchedule(
        id = "sched_morning",
        title = "Morning Sunshine Note",
        hour = 8,
        minute = 15,
        daysOfWeek = setOf(1, 2, 3, 4, 5),
        tone = MessageTone.THOUGHTFUL_EVERYDAY,
        includeMatchedPhoto = false,
        preferredSource = null,
        isEnabled = true,
        deliveryMode = DeliveryMode.NOTIFY_AND_CONFIRM
    ),
    MessageSchedule(
        id = "sched_midweek_work",
        title = "Midweek Cheerleader",
        hour = 13,
        minute = 30,
        daysOfWeek = setOf(3),
        tone = MessageTone.PROUD_SUPPORTIVE,
        includeMatchedPhoto = false,
        preferredSource = InsightSource.LINKEDIN,
        isEnabled = true,
        deliveryMode = DeliveryMode.NOTIFY_AND_CONFIRM
    ),
    MessageSchedule(
        id = "sched_friday_date",
        title = "Friday Date Night Teaser",
        hour = 16,
        minute = 0,
        daysOfWeek = setOf(5),
        tone = MessageTone.PLAYFUL,
        includeMatchedPhoto = false,
        preferredSource = InsightSource.FACEBOOK,
        isEnabled = true,
        deliveryMode = DeliveryMode.NOTIFY_AND_CONFIRM
    ),
    MessageSchedule(
        id = "sched_sunday_photo",
        title = "Sunday Photo Throwback",
        hour = 10,
        minute = 30,
        daysOfWeek = setOf(7),
        tone = MessageTone.NOSTALGIC_MEMORY,
        includeMatchedPhoto = true,
        preferredSource = InsightSource.GOOGLE_PHOTOS,
        isEnabled = true,
        deliveryMode = DeliveryMode.NOTIFY_AND_CONFIRM
    )
)
