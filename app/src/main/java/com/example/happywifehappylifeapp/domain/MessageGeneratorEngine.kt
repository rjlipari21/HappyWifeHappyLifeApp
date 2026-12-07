package com.example.happywifehappylifeapp.domain

import android.content.Context
import com.example.happywifehappylifeapp.data.model.ContextInsight
import com.example.happywifehappylifeapp.data.model.GeneratedMessage
import com.example.happywifehappylifeapp.data.model.InsightSource
import com.example.happywifehappylifeapp.data.model.LoveLanguage
import com.example.happywifehappylifeapp.data.model.MessageStatus
import com.example.happywifehappylifeapp.data.model.MessageTone
import com.example.happywifehappylifeapp.data.model.SpouseProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import java.time.LocalDate
import java.time.LocalTime
import kotlin.random.Random

object MessageGeneratorEngine {

    suspend fun generateMessage(
        profile: SpouseProfile,
        insights: List<ContextInsight>,
        tone: MessageTone,
        includeMatchedPhoto: Boolean,
        preferredSource: InsightSource? = null,
        previousMessages: List<GeneratedMessage> = emptyList(),
        scheduleId: String? = null,
        geminiApiKey: String = "",
        appContext: Context? = null
    ): GeneratedMessage {
        val selectedPhotoInsight = if (includeMatchedPhoto) {
            pickBestPhotoInsight(insights)
        } else {
            null
        }

        val selectedContextInsight = pickBestContextInsight(
            insights = insights,
            preferredSource = preferredSource,
            tone = tone,
            excludeId = selectedPhotoInsight?.id
        ) ?: selectedPhotoInsight

        val linkedIds = listOfNotNull(selectedPhotoInsight?.id, selectedContextInsight?.id).distinct()
        val specialOccasion = detectUpcomingSpecialDate(profile)

        val contextReason = buildContextReason(
            photoInsight = selectedPhotoInsight,
            contextInsight = selectedContextInsight,
            specialOccasion = specialOccasion,
            profile = profile
        )

        val aiInsightSummary = buildAiUnderstandingSummary(
            photoInsight = selectedPhotoInsight,
            contextInsight = selectedContextInsight
        )

        val recentBodies = previousMessages.take(15).map { it.body.trim().lowercase() }.toSet()

        var generatedBy = if (selectedPhotoInsight?.aiAnalyzedBy != null || selectedContextInsight?.aiAnalyzedBy != null) {
            "On-Device ML Kit Vision + Context AI"
        } else {
            "On-Device Context Engine"
        }

        val geminiBody = if (geminiApiKey.isNotBlank()) {
            tryGeminiMultimodalDraft(
                appContext = appContext,
                apiKey = geminiApiKey.trim(),
                profile = profile,
                photoInsight = selectedPhotoInsight,
                contextInsight = selectedContextInsight,
                tone = tone,
                specialOccasion = specialOccasion,
                recentMessages = previousMessages.take(6).map { it.body }
            )
        } else {
            null
        }

        val body = if (geminiBody != null) {
            generatedBy = if (selectedPhotoInsight?.photoUri != null && appContext != null) {
                "Gemini 2.5 Flash Multimodal Vision"
            } else {
                "Gemini 2.5 Flash AI"
            }
            geminiBody
        } else {
            craftAiInformedLocalMessage(
                profile = profile,
                photoInsight = selectedPhotoInsight,
                contextInsight = selectedContextInsight,
                tone = tone,
                specialOccasion = specialOccasion,
                recentBodies = recentBodies
            )
        }

        return GeneratedMessage(
            scheduleId = scheduleId,
            recipientName = profile.fullName.ifBlank { "My Love" },
            recipientPhone = profile.phoneNumber,
            body = body,
            contextReason = contextReason,
            attachedPhotoUri = selectedPhotoInsight?.photoUri,
            linkedInsightIds = linkedIds,
            tone = tone,
            status = if (scheduleId != null) MessageStatus.SCHEDULED_READY else MessageStatus.DRAFT,
            aiInsightUsed = aiInsightSummary,
            generatedBy = generatedBy
        )
    }

    private fun buildAiUnderstandingSummary(
        photoInsight: ContextInsight?,
        contextInsight: ContextInsight?
    ): String? {
        val parts = buildList {
            if (photoInsight != null) {
                val visual = photoInsight.aiContextSummary
                    ?: photoInsight.detectedLabels.takeIf { it.isNotEmpty() }?.let { "Detected in photo: ${it.joinToString(", ")}" }
                if (!visual.isNullOrBlank()) add("Photo AI: $visual")
            }
            if (contextInsight != null && contextInsight.id != photoInsight?.id) {
                val postAi = contextInsight.aiContextSummary ?: contextInsight.summary
                if (postAi.isNotBlank()) add("${contextInsight.source.displayName} AI: $postAi")
            }
        }
        return parts.joinToString(" • ").takeIf { it.isNotBlank() }
    }

    private fun pickBestPhotoInsight(insights: List<ContextInsight>): ContextInsight? {
        val photoCandidates = insights.filter { !it.photoUri.isNullOrBlank() }
        if (photoCandidates.isEmpty()) {
            return insights.filter { it.source == InsightSource.GOOGLE_PHOTOS }
                .minByOrNull { it.usedCount * 10 - (if (it.isPinned) 5 else 0) }
        }
        val minUsed = photoCandidates.minOf { it.usedCount }
        val pool = photoCandidates.filter { it.usedCount <= minUsed + 1 }
        return pool.sortedByDescending { (if (it.isPinned) 2 else 0) + (if (it.aiContextSummary != null) 1 else 0) }
            .take(4)
            .randomOrNull()
    }

    private fun pickBestContextInsight(
        insights: List<ContextInsight>,
        preferredSource: InsightSource?,
        tone: MessageTone,
        excludeId: String?
    ): ContextInsight? {
        val candidates = insights.filter { it.id != excludeId }
        if (candidates.isEmpty()) return null

        val sourceFiltered = when {
            preferredSource != null -> candidates.filter { it.source == preferredSource }
            tone == MessageTone.PROUD_SUPPORTIVE -> candidates.filter { it.source == InsightSource.LINKEDIN }
            tone == MessageTone.NOSTALGIC_MEMORY -> candidates.filter { it.source == InsightSource.GOOGLE_PHOTOS }
            else -> emptyList()
        }.ifEmpty { candidates }

        val minUsed = sourceFiltered.minOf { it.usedCount }
        val freshPool = sourceFiltered.filter { it.usedCount <= minUsed + 1 }
        return freshPool.sortedByDescending {
            (if (it.isPinned) 2 else 0) + (if (!it.aiContextSummary.isNullOrBlank()) 1 else 0)
        }.take(4).randomOrNull()
    }

    private fun detectUpcomingSpecialDate(profile: SpouseProfile): String? {
        val today = LocalDate.now()
        if (matchesMonthDay(profile.birthday, today)) return "her birthday today"
        if (matchesMonthDay(profile.anniversaryDate, today)) return "your anniversary today"
        if (matchesMonthDay(profile.birthday, today.plusDays(1))) return "her birthday tomorrow"
        if (matchesMonthDay(profile.anniversaryDate, today.plusDays(1))) return "your anniversary tomorrow"
        return null
    }

    private fun matchesMonthDay(rawDate: String, target: LocalDate): Boolean {
        val cleaned = rawDate.trim()
        if (cleaned.isEmpty()) return false
        val nums = Regex("\\d+").findAll(cleaned).map { it.value.toIntOrNull() }.filterNotNull().toList()
        val (month, day) = when (nums.size) {
            2 -> nums[0] to nums[1]
            3 -> if (nums[0] > 31) nums[1] to nums[2] else nums[0] to nums[1]
            else -> return false
        }
        return month == target.monthValue && day == target.dayOfMonth
    }

    private fun buildContextReason(
        photoInsight: ContextInsight?,
        contextInsight: ContextInsight?,
        specialOccasion: String?,
        profile: SpouseProfile
    ): String {
        val parts = mutableListOf<String>()
        if (specialOccasion != null) parts += "Special date: $specialOccasion"
        if (contextInsight != null) {
            val detail = listOfNotNull(
                contextInsight.source.displayName,
                contextInsight.title.takeIf { it.isNotBlank() },
                contextInsight.locationLabel
            ).joinToString(" · ")
            parts += detail
        }
        if (photoInsight != null && photoInsight.id != contextInsight?.id) {
            val photoDetail = listOfNotNull(
                "Photo Vision",
                photoInsight.title.takeIf { it.isNotBlank() } ?: photoInsight.locationLabel
            ).joinToString(" · ")
            parts += photoDetail
        }
        if (parts.isEmpty()) {
            parts += "Tailored to ${profile.loveLanguage.displayName}"
        }
        return parts.joinToString(" + ")
    }

    private fun craftAiInformedLocalMessage(
        profile: SpouseProfile,
        photoInsight: ContextInsight?,
        contextInsight: ContextInsight?,
        tone: MessageTone,
        specialOccasion: String?,
        recentBodies: Set<String>
    ): String {
        val petName = pickPetName(profile)
        val favorite = profile.favoriteThings.randomOrNull()
        val timeGreeting = timeAwareOpener()

        val candidates = mutableListOf<String>()

        if (specialOccasion != null) {
            candidates += "Happy special day, $petName! Thinking about $specialOccasion makes me realize all over again how lucky I am to do life with you. Can't wait to celebrate you properly!"
        }

        // Photo Vision-aware candidates (uses ML Kit / Gemini visual scene details!)
        if (photoInsight != null) {
            val whereWhen = listOfNotNull(
                photoInsight.locationLabel?.let { "in $it" },
                photoInsight.dateLabel.takeIf { it.isNotBlank() && !it.equals("Selected photo", ignoreCase = true) }?.let { "from $it" }
            ).joinToString(" ")

            val visualDetail = extractNaturalVisualDetail(photoInsight)

            if (visualDetail != null) {
                candidates += listOf(
                    "$timeGreeting $petName! Looking at this photo${if (whereWhen.isNotBlank()) " $whereWhen" else ""} — especially $visualDetail — immediately put the biggest smile on my face. Still one of my favorite memories with you.",
                    "Hey $petName, this picture${if (whereWhen.isNotBlank()) " $whereWhen" else ""} popped up and seeing $visualDetail brought back the best feelings. Let's make more moments just like this soon!",
                    "Sending you a little throwback${if (whereWhen.isNotBlank()) " $whereWhen" else ""}, $petName. Something about $visualDetail reminded me how happy life is whenever I'm right next to you."
                )
            } else {
                val fallbackWhere = whereWhen.ifBlank { "of us" }
                candidates += listOf(
                    "$timeGreeting $petName! This photo $fallbackWhere just popped up and immediately made me smile. I still love that memory with you so much.",
                    "Hey $petName — stumbled across this picture $fallbackWhere and had to send it your way. You still give me the exact same butterflies."
                )
            }
        }

        // Facebook / LinkedIn AI-understood post candidates
        if (contextInsight != null && contextInsight.source in setOf(InsightSource.FACEBOOK, InsightSource.LINKEDIN, InsightSource.MANUAL_NOTE)) {
            val postFocus = extractPostConversationHook(contextInsight)
            when (contextInsight.source) {
                InsightSource.LINKEDIN -> {
                    candidates += listOf(
                        "Hey $petName, I was thinking about $postFocus and just wanted to tell you how genuinely proud of you I am. You put so much heart into what you do.",
                        "$timeGreeting $petName! Seeing $postFocus reminded me why I admire your drive so much. Let me treat you tonight to celebrate!"
                    )
                }
                InsightSource.FACEBOOK -> {
                    candidates += listOf(
                        "Hey $petName! Loved seeing what you shared about $postFocus — it totally made me smile today. Let's plan something fun around that together soon!",
                        "$timeGreeting $petName! Thinking about $postFocus made me appreciate all the joy and warmth you bring into our life every single day."
                    )
                }
                else -> {
                    candidates += "Hey $petName, was just thinking about $postFocus and couldn't help grinning. Thank you for being my favorite person."
                }
            }
        }

        val favoriteHook = if (!favorite.isNullOrBlank()) {
            " Also, should I surprise you with $favorite soon?"
        } else {
            ""
        }

        val insideJokeHook = if (profile.insideJokesAndNotes.isNotBlank() && Random.nextBoolean()) {
            " (${profile.insideJokesAndNotes.trim().take(90)})"
        } else {
            ""
        }

        candidates += when (tone) {
            MessageTone.ROMANTIC -> listOf(
                "$timeGreeting $petName. Just wanted to interrupt your day to remind you that you are deeply loved and still the best part of my every day.",
                "Hey $petName — caught myself thinking about how lucky I am to call you mine.$favoriteHook"
            )
            MessageTone.PLAYFUL -> listOf(
                "Quick PSA, $petName: you're unfairly cute and I'm still ridiculously into you.$favoriteHook",
                "Just checking in on my favorite person, $petName. Ready for me to steal you away for a date night soon?$insideJokeHook"
            )
            MessageTone.PROUD_SUPPORTIVE -> listOf(
                "Hey $petName, I see how much you juggle every day and I'm genuinely in awe of you. Tell me one thing I can take off your plate tonight.",
                "$timeGreeting $petName! Whatever today throws at you, you've got this — and I've always got your back.$favoriteHook"
            )
            MessageTone.NOSTALGIC_MEMORY -> listOf(
                "Hey $petName, my mind wandered back to our favorite memories today, and every single favorite chapter of mine has you in it.$insideJokeHook",
                "$timeGreeting $petName! Looking back at our favorite moments just makes me even more excited for all the memories ahead of us."
            )
            MessageTone.THOUGHTFUL_EVERYDAY -> listOf(
                loveLanguageLine(profile.loveLanguage, petName, favorite),
                "$timeGreeting $petName! Sending a little warmth your way today. Thank you for everything you do that makes our life so special.$favoriteHook"
            )
        }

        val unseen = candidates.filter { it.trim().lowercase() !in recentBodies }
        val pool = unseen.ifEmpty { candidates }
        val prioritized = pool.take(maxOf(1, pool.size - 2))
        return prioritized.random()
    }

    private fun extractNaturalVisualDetail(photo: ContextInsight): String? {
        val aiText = photo.aiContextSummary?.trim().orEmpty()
        if (aiText.startsWith("Visual scene shows ", ignoreCase = true)) {
            return aiText.removePrefix("Visual scene shows ")
                .substringBefore('.')
                .substringBefore(" in ")
                .substringBefore(" on ")
                .trim()
                .takeIf { it.length >= 4 }
        }
        if (aiText.isNotBlank() && photo.aiAnalyzedBy?.contains("Gemini") == true) {
            return aiText.substringBefore('.').trim().decapitalizeFirst().take(95)
        }
        val labels = photo.detectedLabels
        if (labels.isNotEmpty()) {
            val lower = labels.map { it.lowercase() }
            return when {
                lower.any { it.contains("beach") || it.contains("ocean") || it.contains("sea") } -> "our time by the water"
                lower.any { it.contains("sunset") || it.contains("sky") } -> "that golden-hour sky"
                lower.any { it.contains("smile") || it.contains("happy") } -> "that gorgeous smile of yours"
                lower.any { it.contains("food") || it.contains("coffee") || it.contains("restaurant") } -> "our food & drink date"
                lower.any { it.contains("mountain") || it.contains("forest") || it.contains("hiking") } -> "being outdoors together"
                lower.any { it.contains("dog") || it.contains("cat") || it.contains("pet") } -> "that sweet pet moment"
                else -> "the ${labels.take(2).joinToString(" & ").lowercase()}"
            }
        }
        return null
    }

    private fun extractPostConversationHook(insight: ContextInsight): String {
        val summary = (insight.summary).trim()
        val title = insight.title.trim()
        if (title.isNotBlank() &&
            !title.equals("Facebook Highlight", ignoreCase = true) &&
            !title.equals("LinkedIn Update", ignoreCase = true)
        ) {
            return "${title.decapitalizeFirst()} (${summary.substringBefore('.').take(85)})"
        }
        return summary.substringBefore('.').take(95).ifBlank { "what you shared recently" }
    }

    private fun String.decapitalizeFirst(): String =
        replaceFirstChar { if (it.isUpperCase()) it.lowercase() else it.toString() }

    private fun loveLanguageLine(language: LoveLanguage, petName: String, favorite: String?): String {
        return when (language) {
            LoveLanguage.WORDS_OF_AFFIRMATION ->
                "Just wanted to tell you out loud today, $petName: I appreciate your kindness, your laugh, and the way you light up every room."
            LoveLanguage.QUALITY_TIME ->
                "Hey $petName — phones away tonight, just us catching up? I've been missing uninterrupted time with you."
            LoveLanguage.ACTS_OF_SERVICE ->
                "Hey $petName! Tell me one errand or chore I can handle for you today so you can actually relax later."
            LoveLanguage.RECEIVING_GIFTS ->
                if (!favorite.isNullOrBlank()) {
                    "Thinking of you, $petName — tempted to surprise you with $favorite soon just because you deserve it."
                } else {
                    "Saw something today that instantly reminded me of you, $petName!"
                }
            LoveLanguage.PHYSICAL_TOUCH ->
                "Hey $petName, officially reserving a long hug and couch cuddles with you the second we're home."
        }
    }

    private fun pickPetName(profile: SpouseProfile): String {
        val options = buildList {
            addAll(profile.nicknames.map { it.trim() }.filter { it.isNotBlank() })
            if (profile.firstName.isNotBlank()) add(profile.firstName)
        }
        return options.randomOrNull() ?: "babe"
    }

    private fun timeAwareOpener(): String {
        val hour = LocalTime.now().hour
        return when {
            hour < 12 -> "Good morning,"
            hour < 17 -> "Hope your afternoon is going great,"
            else -> "Hey"
        }
    }

    /**
     * Multimodal Gemini 2.5 Flash message drafter: passes the actual attached photo bytes (if present)
     * AND the AI-analyzed Facebook/LinkedIn post context so the LLM truly understands both visual and
     * social context when composing the text message.
     */
    private suspend fun tryGeminiMultimodalDraft(
        appContext: Context?,
        apiKey: String,
        profile: SpouseProfile,
        photoInsight: ContextInsight?,
        contextInsight: ContextInsight?,
        tone: MessageTone,
        specialOccasion: String?,
        recentMessages: List<String>
    ): String? = withContext(Dispatchers.IO) {
        try {
            val base64Photo = if (appContext != null && !photoInsight?.photoUri.isNullOrBlank()) {
                AiContextAnalyzer.encodePhotoBase64(appContext, photoInsight!!.photoUri!!)
            } else {
                null
            }

            val prompt = buildString {
                appendLine("You are helping a loving husband/boyfriend craft ONE authentic, warm, deeply personal SMS text message (2-3 sentences max, no hashtags, no quotation marks wrapping the message) to his partner ${profile.fullName.ifBlank { "" }}.")
                appendLine("Pet names she loves: ${profile.nicknames.joinToString(", ").ifBlank { "Babe" }}")
                appendLine("Requested tone: ${tone.displayName} (${tone.description})")
                appendLine("Her love language: ${profile.loveLanguage.displayName}")
                if (profile.favoriteThings.isNotEmpty()) {
                    appendLine("Her favorite things: ${profile.favoriteThings.joinToString(", ")}")
                }
                if (profile.insideJokesAndNotes.isNotBlank()) {
                    appendLine("Relationship memory / inside joke note: ${profile.insideJokesAndNotes}")
                }
                if (specialOccasion != null) {
                    appendLine("Important occasion: $specialOccasion")
                }
                if (contextInsight != null) {
                    appendLine("Recent ${contextInsight.source.displayName} post/context: ${contextInsight.title} — ${contextInsight.aiContextSummary ?: contextInsight.summary}")
                }
                if (photoInsight != null) {
                    appendLine("This text will include an attached photo (${photoInsight.dateLabel}${photoInsight.locationLabel?.let { ", $it" }.orEmpty()}).")
                    if (!photoInsight.aiContextSummary.isNullOrBlank()) {
                        appendLine("Photo visual analysis: ${photoInsight.aiContextSummary}")
                    }
                    if (photoInsight.detectedLabels.isNotEmpty()) {
                        appendLine("Detected visual elements: ${photoInsight.detectedLabels.joinToString(", ")}")
                    }
                    if (base64Photo != null) {
                        appendLine("Look directly at the attached image and naturally mention a specific genuine visual detail or vibe from the photo so the message feels heartfelt and observant.")
                    }
                }
                if (recentMessages.isNotEmpty()) {
                    appendLine("Ensure the wording and opening feel fresh and distinct from these previous texts:")
                    recentMessages.forEach { appendLine("- $it") }
                }
            }

            val payload = buildJsonObject {
                put("contents", buildJsonArray {
                    add(buildJsonObject {
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", JsonPrimitive(prompt)) })
                            if (base64Photo != null) {
                                add(buildJsonObject {
                                    put("inline_data", buildJsonObject {
                                        put("mime_type", JsonPrimitive("image/jpeg"))
                                        put("data", JsonPrimitive(base64Photo))
                                    })
                                })
                            }
                        })
                    })
                })
            }.toString()

            AiContextAnalyzer.callGeminiEndpoint(apiKey, payload)
                ?.removeSurrounding("\"")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }
}
