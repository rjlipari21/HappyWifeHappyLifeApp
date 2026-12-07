package com.example.happywifehappylifeapp.domain

import com.example.happywifehappylifeapp.data.model.ContextInsight
import com.example.happywifehappylifeapp.data.model.GeneratedMessage
import com.example.happywifehappylifeapp.data.model.InsightSource
import com.example.happywifehappylifeapp.data.model.LoveLanguage
import com.example.happywifehappylifeapp.data.model.MessageStatus
import com.example.happywifehappylifeapp.data.model.MessageTone
import com.example.happywifehappylifeapp.data.model.SpouseProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalTime
import kotlin.random.Random

object MessageGeneratorEngine {

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun generateMessage(
        profile: SpouseProfile,
        insights: List<ContextInsight>,
        tone: MessageTone,
        includeMatchedPhoto: Boolean,
        preferredSource: InsightSource? = null,
        previousMessages: List<GeneratedMessage> = emptyList(),
        scheduleId: String? = null,
        geminiApiKey: String = ""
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

        val recentBodies = previousMessages.take(15).map { it.body.trim().lowercase() }.toSet()

        val body = if (geminiApiKey.isNotBlank()) {
            tryGeminiGeneration(
                apiKey = geminiApiKey.trim(),
                profile = profile,
                photoInsight = selectedPhotoInsight,
                contextInsight = selectedContextInsight,
                tone = tone,
                specialOccasion = specialOccasion,
                recentMessages = previousMessages.take(5).map { it.body }
            ) ?: craftLocalContextualMessage(
                profile = profile,
                photoInsight = selectedPhotoInsight,
                contextInsight = selectedContextInsight,
                tone = tone,
                specialOccasion = specialOccasion,
                recentBodies = recentBodies
            )
        } else {
            craftLocalContextualMessage(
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
            status = if (scheduleId != null) MessageStatus.SCHEDULED_READY else MessageStatus.DRAFT
        )
    }

    private fun pickBestPhotoInsight(insights: List<ContextInsight>): ContextInsight? {
        val photoCandidates = insights.filter { !it.photoUri.isNullOrBlank() }
        if (photoCandidates.isEmpty()) {
            return insights.filter { it.source == InsightSource.GOOGLE_PHOTOS }
                .minByOrNull { it.usedCount * 10 - (if (it.isPinned) 5 else 0) }
        }
        val minUsed = photoCandidates.minOf { it.usedCount }
        val pool = photoCandidates.filter { it.usedCount <= minUsed + 1 }
        return pool.sortedByDescending { if (it.isPinned) 1 else 0 }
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
        return freshPool.sortedByDescending { (if (it.isPinned) 2 else 0) + (if (it.matchedKeywords.isNotEmpty()) 1 else 0) }
            .take(4)
            .randomOrNull()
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
                "Attached photo",
                photoInsight.locationLabel ?: photoInsight.dateLabel.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
            parts += photoDetail
        }
        if (parts.isEmpty()) {
            parts += "Tailored to ${profile.loveLanguage.displayName}"
            if (profile.favoriteThings.isNotEmpty()) {
                parts += "Favorite: ${profile.favoriteThings.first()}"
            }
        }
        return parts.joinToString(" + ")
    }

    private fun craftLocalContextualMessage(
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

        // 1. Special occasion priority
        if (specialOccasion != null) {
            candidates += "Happy special day, $petName! Thinking about $specialOccasion makes me realize all over again how lucky I am to do life with you. Can't wait to celebrate you properly!"
        }

        // 2. Photo throwback contextualization
        if (photoInsight != null) {
            val whereWhen = listOfNotNull(
                photoInsight.locationLabel?.let { "in $it" },
                photoInsight.dateLabel.takeIf { it.isNotBlank() && !it.equals("Selected photo", ignoreCase = true) }?.let { "from $it" }
            ).joinToString(" ").ifBlank { "of us" }

            candidates += listOf(
                "$timeGreeting $petName! This photo $whereWhen just popped up and immediately made me smile. I still love that memory with you so much.",
                "Hey $petName — stumbled across this picture $whereWhen and had to send it your way. You still give me the exact same butterflies.",
                "Just a random throwback $whereWhen, $petName. Looking at this reminded me that every single favorite moment of mine has you in it."
            )
        }

        // 3. LinkedIn / Work milestone contextualization
        if (contextInsight?.source == InsightSource.LINKEDIN) {
            val snippet = shortenInsightHook(contextInsight)
            candidates += listOf(
                "Hey $petName, I just wanted to pause and tell you how wildly proud of you I am — especially with $snippet. You work so hard and make it look effortless.",
                "$timeGreeting $petName! Seeing how much heart you put into $snippet reminds me why I admire you so much. Dinner or your favorite treat is on me soon!",
                "Quick reminder in the middle of your week, $petName: you are crushing it with $snippet, and I'm always your #1 fan."
            )
        }

        // 4. Facebook / Lifestyle highlight contextualization
        if (contextInsight?.source == InsightSource.FACEBOOK) {
            val snippet = shortenInsightHook(contextInsight)
            candidates += listOf(
                "Hey $petName! Thinking about $snippet put the biggest smile on my face today. Let's plan something fun around that soon — just you and me.",
                "$timeGreeting $petName! I love how much joy you find in little moments like $snippet. Watching you be happy is honestly my favorite thing.",
                "Random thought, $petName — after seeing $snippet, I'm officially inspired to spoil you this weekend. What sounds best to you?"
            )
        }

        // 5. Personal note / inside joke
        if (contextInsight?.source == InsightSource.MANUAL_NOTE) {
            val snippet = shortenInsightHook(contextInsight)
            candidates += "Hey $petName, was just thinking about $snippet and couldn't help grinning. Thank you for being my favorite person."
        }

        // 6. Tone + Love Language + Favorites rich pool (always ensures unique variations)
        val favoriteHook = if (!favorite.isNullOrBlank()) {
            " Also, would bringing home $favorite earn me bonus points later?"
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
                "$timeGreeting $petName. Just wanted to interrupt your day to remind you that you are deeply loved, completely appreciated, and still the best part of my every day.",
                "Hey $petName — no big reason for this text, I just caught myself thinking about how lucky I am to call you mine.$favoriteHook",
                "If I had to pick my favorite place in the world, $petName, it would always be right next to you. Counting down until I see you later."
            )
            MessageTone.PLAYFUL -> listOf(
                "Quick PSA, $petName: you're unfairly cute and I'm still ridiculously into you. Just thought you should know.$favoriteHook",
                "Hey $petName! On a scale of 1 to 10, how ready are you for me to steal you away for date night soon?",
                "Just checking in on my favorite troublemaker, $petName. Hope your day is almost as awesome as you are!$insideJokeHook"
            )
            MessageTone.PROUD_SUPPORTIVE -> listOf(
                "Hey $petName, I see how much you juggle every single day and I am genuinely in awe of you. Tell me one thing I can take off your plate tonight.",
                "$timeGreeting $petName! Whatever today throws at you, you've got this — and I've always got your back.$favoriteHook",
                "Just a little mid-day cheer from your biggest fan, $petName. I love watching you chase your goals and shine."
            )
            MessageTone.NOSTALGIC_MEMORY -> listOf(
                "Hey $petName, my mind wandered back to some of our favorite memories together today, and I realized my favorite chapters are all the ones with you.",
                "Thinking about how far we've come together, $petName. Still can't believe how good life feels with you by my side.$insideJokeHook",
                "$timeGreeting $petName! Every time I look back at our favorite moments, it just makes me even more excited for all the memories we haven't made yet."
            )
            MessageTone.THOUGHTFUL_EVERYDAY -> listOf(
                loveLanguageLine(profile.loveLanguage, petName, favorite),
                "$timeGreeting $petName! Hope your day is treating you kindly. Let me know if you need anything — or just a really big hug when we're home.",
                "Hey $petName, just sending a little warmth your way today. Thank you for everything you do that makes our life so special.$favoriteHook"
            )
        }

        val unseen = candidates.filter { it.trim().lowercase() !in recentBodies }
        val pool = unseen.ifEmpty { candidates }

        // Prefer contextual candidates (first half) when available
        val contextualCut = pool.take(maxOf(1, pool.size - 2))
        return contextualCut.random()
    }

    private fun loveLanguageLine(language: LoveLanguage, petName: String, favorite: String?): String {
        return when (language) {
            LoveLanguage.WORDS_OF_AFFIRMATION ->
                "Just wanted to tell you out loud today, $petName: I appreciate your kindness, your laugh, and the way you light up every room you walk into."
            LoveLanguage.QUALITY_TIME ->
                "Hey $petName — phones away tonight, just us catching up? I've been missing uninterrupted time with you."
            LoveLanguage.ACTS_OF_SERVICE ->
                "Hey $petName! Tell me one errand or chore I can handle for you today so you can actually relax later."
            LoveLanguage.RECEIVING_GIFTS ->
                if (!favorite.isNullOrBlank()) {
                    "Thinking of you, $petName — I'm tempted to surprise you with $favorite soon just because you deserve it."
                } else {
                    "Saw something today that instantly reminded me of you, $petName. Can't wait to spoil you a little soon!"
                }
            LoveLanguage.PHYSICAL_TOUCH ->
                "Hey $petName, officially reserving a long hug and couch cuddles with you the second we're both home."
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

    private fun shortenInsightHook(insight: ContextInsight): String {
        val cleanTitle = insight.title.trim()
        if (cleanTitle.isNotBlank() && !cleanTitle.endsWith("Update") && !cleanTitle.endsWith("Highlight")) {
            return cleanTitle.lowercase().replaceFirstChar { it.lowercase() }
        }
        val firstSentence = insight.summary
            .substringBefore('.')
            .substringBefore('!')
            .trim()
            .take(80)
        return if (firstSentence.isNotBlank()) "\"$firstSentence\"" else "what you shared recently"
    }

    private suspend fun tryGeminiGeneration(
        apiKey: String,
        profile: SpouseProfile,
        photoInsight: ContextInsight?,
        contextInsight: ContextInsight?,
        tone: MessageTone,
        specialOccasion: String?,
        recentMessages: List<String>
    ): String? = withContext(Dispatchers.IO) {
        try {
            val prompt = buildString {
                appendLine("Write ONE short, warm, natural SMS text message (2-3 sentences max, no hashtags, no quotes around the whole message) from a loving partner to ${profile.fullName.ifBlank { "his significant other" }}.")
                appendLine("Pet names she likes: ${profile.nicknames.joinToString(", ").ifBlank { "Babe" }}")
                appendLine("Tone: ${tone.displayName} (${tone.description})")
                appendLine("Love language: ${profile.loveLanguage.displayName}")
                if (profile.favoriteThings.isNotEmpty()) {
                    appendLine("Favorite things: ${profile.favoriteThings.joinToString(", ")}")
                }
                if (profile.insideJokesAndNotes.isNotBlank()) {
                    appendLine("Relationship note: ${profile.insideJokesAndNotes}")
                }
                if (specialOccasion != null) {
                    appendLine("Special date context: $specialOccasion")
                }
                if (contextInsight != null) {
                    appendLine("Recent ${contextInsight.source.displayName} context: ${contextInsight.title} — ${contextInsight.summary}")
                }
                if (photoInsight != null) {
                    appendLine("An attached throwback photo will accompany this text: ${photoInsight.title} (${photoInsight.dateLabel}${photoInsight.locationLabel?.let { ", $it" }.orEmpty()}). Reference the photo naturally.")
                }
                if (recentMessages.isNotEmpty()) {
                    appendLine("Make it unique and different from these recent messages:")
                    recentMessages.forEach { appendLine("- $it") }
                }
            }

            val requestJson = buildJsonObject {
                put("contents", buildJsonArray {
                    add(buildJsonObject {
                        put("parts", buildJsonArray {
                            add(JsonObject(mapOf("text" to JsonPrimitive(prompt))))
                        })
                    })
                })
            }.toString()

            val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey"
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                connectTimeout = 10_000
                readTimeout = 15_000
            }
            conn.outputStream.use { it.write(requestJson.toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            val responseText = if (code in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                ""
            }
            conn.disconnect()

            if (responseText.isBlank()) return@withContext null
            val root = json.parseToJsonElement(responseText).jsonObject
            root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("content")?.jsonObject
                ?.get("parts")?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("text")?.jsonPrimitive?.content
                ?.trim()
                ?.removeSurrounding("\"")
                ?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }
}
