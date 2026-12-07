package com.example.happywifehappylifeapp.data.connectors

import com.example.happywifehappylifeapp.data.model.ContextInsight
import com.example.happywifehappylifeapp.data.model.InsightSource
import com.example.happywifehappylifeapp.data.model.SpouseProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SocialSyncResult(
    val insights: List<ContextInsight>,
    val statusMessage: String
)

object SocialContextAnalyzer {

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Reads Facebook context via Graph API (when an OAuth token is provided) or parses
     * public OpenGraph metadata from the configured Facebook profile URL.
     */
    suspend fun syncFacebook(
        profile: SpouseProfile,
        accessToken: String
    ): SocialSyncResult = withContext(Dispatchers.IO) {
        val token = accessToken.trim()
        if (token.isNotEmpty()) {
            return@withContext fetchFacebookGraphPosts(token, profile)
        }

        val url = normalizeUrl(profile.facebookProfileUrl, "https://www.facebook.com/")
            ?: return@withContext SocialSyncResult(
                insights = emptyList(),
                statusMessage = "Add a Facebook profile URL in Profile (or share a Facebook post directly into this app)."
            )

        return@withContext fetchOpenGraphMetadata(
            urlString = url,
            source = InsightSource.FACEBOOK,
            profile = profile
        )
    }

    /**
     * Reads LinkedIn context via LinkedIn API (when an OAuth token is provided) or parses
     * public OpenGraph metadata from the configured LinkedIn profile URL.
     */
    suspend fun syncLinkedIn(
        profile: SpouseProfile,
        accessToken: String
    ): SocialSyncResult = withContext(Dispatchers.IO) {
        val token = accessToken.trim()
        if (token.isNotEmpty()) {
            return@withContext fetchLinkedInApiProfile(token, profile)
        }

        val url = normalizeUrl(profile.linkedinProfileUrl, "https://www.linkedin.com/in/")
            ?: return@withContext SocialSyncResult(
                insights = emptyList(),
                statusMessage = "Add a LinkedIn profile URL in Profile (or share a LinkedIn post directly into this app)."
            )

        return@withContext fetchOpenGraphMetadata(
            urlString = url,
            source = InsightSource.LINKEDIN,
            profile = profile
        )
    }

    /**
     * Analyzes pasted or Android Share-Sheet text/links from Facebook or LinkedIn and extracts
     * structured relationship context, topic tags, and spouse keyword matches.
     */
    fun analyzeSharedPost(
        rawText: String,
        explicitSource: InsightSource? = null,
        profile: SpouseProfile
    ): ContextInsight {
        val cleaned = rawText.trim()
        val detectedSource = explicitSource ?: when {
            cleaned.contains("linkedin.com", ignoreCase = true) ||
                listOf("promoted", "new role", "work anniversary", "launch", "team", "keynote", "conference")
                    .any { cleaned.contains(it, ignoreCase = true) } -> InsightSource.LINKEDIN
            cleaned.contains("facebook.com", ignoreCase = true) ||
                cleaned.contains("fb.watch", ignoreCase = true) -> InsightSource.FACEBOOK
            else -> InsightSource.MANUAL_NOTE
        }

        val topicTitle = detectTopicTitle(cleaned, detectedSource)
        val keywords = buildList {
            addAll(profile.matchKeywords().filter { cleaned.lowercase().contains(it) })
            add(detectedSource.displayName.lowercase())
            extractTopicKeywords(cleaned).forEach { add(it) }
        }.distinct().take(5)

        val dateLabel = SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date())

        return ContextInsight(
            source = detectedSource,
            title = topicTitle,
            summary = cleaned.take(360),
            dateLabel = dateLabel,
            matchedKeywords = keywords
        )
    }

    private fun fetchFacebookGraphPosts(token: String, profile: SpouseProfile): SocialSyncResult {
        return try {
            val endpoint = "https://graph.facebook.com/v19.0/me/posts?fields=message,story,created_time&limit=10&access_token=$token"
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 12_000
            }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            conn.disconnect()

            if (code !in 200..299) {
                return SocialSyncResult(
                    emptyList(),
                    "Facebook Graph API returned HTTP $code. Verify token permissions or use Quick Import / Share from Facebook."
                )
            }

            val data = json.parseToJsonElement(body).jsonObject["data"]?.jsonArray.orEmpty()
            val insights = data.mapNotNull { el ->
                val obj = el.jsonObject
                val message = obj["message"]?.jsonPrimitive?.content
                    ?: obj["story"]?.jsonPrimitive?.content
                    ?: return@mapNotNull null
                val created = obj["created_time"]?.jsonPrimitive?.content?.take(10).orEmpty()
                ContextInsight(
                    source = InsightSource.FACEBOOK,
                    title = detectTopicTitle(message, InsightSource.FACEBOOK),
                    summary = message.take(320),
                    dateLabel = created.ifBlank { "Recent Facebook post" },
                    matchedKeywords = (profile.matchKeywords().filter { message.lowercase().contains(it) } + "facebook").distinct()
                )
            }

            SocialSyncResult(
                insights = insights,
                statusMessage = if (insights.isNotEmpty()) {
                    "Synced ${insights.size} Facebook updates via Graph API."
                } else {
                    "Connected to Facebook Graph API, but no recent text posts were returned."
                }
            )
        } catch (e: Exception) {
            SocialSyncResult(emptyList(), "Facebook sync failed: ${e.localizedMessage ?: "network error"}")
        }
    }

    private fun fetchLinkedInApiProfile(token: String, profile: SpouseProfile): SocialSyncResult {
        return try {
            val conn = (URL("https://api.linkedin.com/v2/userinfo").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Authorization", "Bearer $token")
                connectTimeout = 10_000
                readTimeout = 12_000
            }
            val code = conn.responseCode
            val body = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() }.orEmpty()
            conn.disconnect()

            if (code !in 200..299) {
                return SocialSyncResult(
                    emptyList(),
                    "LinkedIn API returned HTTP $code. Verify token or share a LinkedIn post directly into the app."
                )
            }

            val obj = json.parseToJsonElement(body).jsonObject
            val name = obj["name"]?.jsonPrimitive?.content ?: profile.fullName.ifBlank { "Partner" }
            val insight = ContextInsight(
                source = InsightSource.LINKEDIN,
                title = "LinkedIn Profile Connected",
                summary = "Connected LinkedIn account for $name. Share or paste work milestones to craft proud & supportive texts.",
                dateLabel = SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date()),
                matchedKeywords = listOf(name.lowercase(), "linkedin")
            )
            SocialSyncResult(listOf(insight), "Synced LinkedIn profile via API.")
        } catch (e: Exception) {
            SocialSyncResult(emptyList(), "LinkedIn sync failed: ${e.localizedMessage ?: "network error"}")
        }
    }

    private fun fetchOpenGraphMetadata(
        urlString: String,
        source: InsightSource,
        profile: SpouseProfile
    ): SocialSyncResult {
        return try {
            val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                connectTimeout = 8_000
                readTimeout = 10_000
            }
            val code = conn.responseCode
            val html = if (code in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }.take(120_000)
            } else {
                ""
            }
            conn.disconnect()

            if (html.isBlank()) {
                return SocialSyncResult(
                    emptyList(),
                    "${source.displayName} requires login to read private posts (HTTP $code). Tip: Tap 'Quick Import' below or use Android Share from the ${source.displayName} app!"
                )
            }

            val ogTitle = extractMetaContent(html, "og:title")
                ?: Regex("<title>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                    .find(html)?.groupValues?.getOrNull(1)?.trim()
            val ogDesc = extractMetaContent(html, "og:description")
                ?: extractMetaContent(html, "description")

            val blocked = listOf("log in", "sign in", "join linkedin", "security verification")
                .any { (ogTitle.orEmpty() + " " + ogDesc.orEmpty()).contains(it, ignoreCase = true) }

            if (blocked || (ogTitle.isNullOrBlank() && ogDesc.isNullOrBlank())) {
                return SocialSyncResult(
                    emptyList(),
                    "${source.displayName} protected this profile behind a login wall. Tip: Share any post from the ${source.displayName} app to Happy Wife, Happy Life or paste it via Quick Import!"
                )
            }

            val cleanTitle = decodeHtml(ogTitle.orEmpty()).ifBlank { "${source.displayName} Profile Highlight" }
            val cleanDesc = decodeHtml(ogDesc.orEmpty()).ifBlank { "Public highlight read from $urlString" }
            val matched = (profile.matchKeywords().filter {
                "$cleanTitle $cleanDesc".lowercase().contains(it)
            } + source.displayName.lowercase()).distinct()

            val insight = ContextInsight(
                source = source,
                title = cleanTitle.take(64),
                summary = cleanDesc.take(320),
                dateLabel = SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date()),
                matchedKeywords = matched
            )
            SocialSyncResult(
                insights = listOf(insight),
                statusMessage = "Read public ${source.displayName} profile highlight for ${profile.firstName.ifBlank { "your partner" }}!"
            )
        } catch (e: Exception) {
            SocialSyncResult(
                emptyList(),
                "Couldn't fetch ${source.displayName} URL (${e.localizedMessage ?: "blocked"}). Use Quick Import or Share from the ${source.displayName} app!"
            )
        }
    }

    private fun extractMetaContent(html: String, property: String): String? {
        val patterns = listOf(
            Regex("""<meta[^>]+(?:property|name)=["']$property["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE),
            Regex("""<meta[^>]+content=["']([^"']+)["'][^>]+(?:property|name)=["']$property["']""", RegexOption.IGNORE_CASE)
        )
        for (p in patterns) {
            val match = p.find(html)?.groupValues?.getOrNull(1)?.trim()
            if (!match.isNullOrBlank()) return match
        }
        return null
    }

    private fun decodeHtml(text: String): String = text
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun normalizeUrl(raw: String, prefix: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            prefix + trimmed.removePrefix("@").removePrefix("/")
        }
    }

    private fun detectTopicTitle(text: String, source: InsightSource): String {
        val lower = text.lowercase()
        return when {
            listOf("promot", "new role", "new job", "excited to announce", "started a new position").any { lower.contains(it) } ->
                "Career Milestone & Big News"
            listOf("launch", "shipped", "project", "deadline", "presentation", "keynote").any { lower.contains(it) } ->
                "Big Work Project Win"
            listOf("travel", "vacation", "flight", "beach", "mountain", "cabin", "trip").any { lower.contains(it) } ->
                "Travel & Getaway Inspiration"
            listOf("coffee", "dinner", "brunch", "restaurant", "recipe", "baking", "food").any { lower.contains(it) } ->
                "Foodie Moment"
            listOf("flower", "garden", "market", "sunset", "walk", "hike").any { lower.contains(it) } ->
                "Little Joys & Outdoors"
            listOf("tired", "busy week", "long day", "exhausted", "monday").any { lower.contains(it) } ->
                "Busy Week Needs Extra Love"
            source == InsightSource.LINKEDIN -> "LinkedIn Update"
            source == InsightSource.FACEBOOK -> "Facebook Highlight"
            else -> "Personal Memory Note"
        }
    }

    private fun extractTopicKeywords(text: String): List<String> {
        val lower = text.lowercase()
        val dictionary = listOf(
            "work", "launch", "promotion", "travel", "beach", "coffee",
            "dinner", "flowers", "family", "weekend", "sunset", "birthday", "anniversary"
        )
        return dictionary.filter { lower.contains(it) }
    }
}
