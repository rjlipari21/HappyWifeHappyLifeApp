package com.example.happywifehappylifeapp.data.connectors

import android.content.Context
import android.net.Uri
import com.example.happywifehappylifeapp.data.model.ContextInsight
import com.example.happywifehappylifeapp.data.model.InsightSource
import com.example.happywifehappylifeapp.data.model.SpouseProfile
import com.example.happywifehappylifeapp.domain.AiContextAnalyzer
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
    val statusMessage: String,
    /**
     * True when Facebook/LinkedIn blocked unauthenticated background scraping with a login wall,
     * signaling the UI to open the In-App Authenticated Social Reader (WebView) instead of showing an error.
     */
    val openInteractiveWebReader: Boolean = false,
    val resolvedUrl: String? = null
)

object SocialContextAnalyzer {

    private val json = Json { ignoreUnknownKeys = true }

    fun resolveFacebookUrl(profile: SpouseProfile): String {
        return normalizeUrl(profile.facebookProfileUrl, "https://m.facebook.com/")
            ?.replace("://www.facebook.com/", "://m.facebook.com/")
            ?: "https://m.facebook.com/"
    }

    fun resolveLinkedInUrl(profile: SpouseProfile): String {
        return normalizeUrl(profile.linkedinProfileUrl, "https://www.linkedin.com/in/")
            ?: "https://www.linkedin.com/"
    }

    /**
     * Attempts Graph API (if token provided) or public link-preview metadata, and if Facebook
     * requires login (which blocks raw background HTTP scraping), automatically hands off to the
     * In-App Authenticated Browser Reader so the user never hits a "blocked" dead end.
     */
    suspend fun syncFacebook(
        profile: SpouseProfile,
        accessToken: String,
        geminiApiKey: String = ""
    ): SocialSyncResult = withContext(Dispatchers.IO) {
        val token = accessToken.trim()
        if (token.isNotEmpty()) {
            return@withContext fetchFacebookGraphPosts(token, profile, geminiApiKey)
        }

        val mobileUrl = resolveFacebookUrl(profile)
        if (profile.facebookProfileUrl.isBlank()) {
            return@withContext SocialSyncResult(
                insights = emptyList(),
                statusMessage = "Opening Facebook Reader — sign in once and tap 'AI Read Visible Page' on her profile or post.",
                openInteractiveWebReader = true,
                resolvedUrl = mobileUrl
            )
        }

        val publicUrl = normalizeUrl(profile.facebookProfileUrl, "https://www.facebook.com/") ?: mobileUrl
        return@withContext fetchPublicPreviewOrFallbackToReader(
            publicUrl = publicUrl,
            readerUrl = mobileUrl,
            source = InsightSource.FACEBOOK,
            profile = profile,
            geminiApiKey = geminiApiKey
        )
    }

    suspend fun syncLinkedIn(
        profile: SpouseProfile,
        accessToken: String,
        geminiApiKey: String = ""
    ): SocialSyncResult = withContext(Dispatchers.IO) {
        val token = accessToken.trim()
        if (token.isNotEmpty()) {
            return@withContext fetchLinkedInApiProfile(token, profile)
        }

        val readerUrl = resolveLinkedInUrl(profile)
        if (profile.linkedinProfileUrl.isBlank()) {
            return@withContext SocialSyncResult(
                insights = emptyList(),
                statusMessage = "Opening LinkedIn Reader — navigate to her profile/post and tap 'AI Read Visible Page'.",
                openInteractiveWebReader = true,
                resolvedUrl = readerUrl
            )
        }

        return@withContext fetchPublicPreviewOrFallbackToReader(
            publicUrl = readerUrl,
            readerUrl = readerUrl,
            source = InsightSource.LINKEDIN,
            profile = profile,
            geminiApiKey = geminiApiKey
        )
    }

    /**
     * Runs AI post comprehension on text captured from the in-app Facebook/LinkedIn WebView reader,
     * Android Share Sheet, or pasted post dialog.
     */
    suspend fun analyzeSharedOrCapturedPost(
        rawText: String,
        explicitSource: InsightSource? = null,
        profile: SpouseProfile,
        geminiApiKey: String = ""
    ): ContextInsight {
        val cleaned = rawText.trim()
        val detectedSource = explicitSource ?: when {
            cleaned.contains("linkedin.com", ignoreCase = true) ||
                listOf("promoted", "new role", "work anniversary", "launch", "keynote")
                    .any { cleaned.contains(it, ignoreCase = true) } -> InsightSource.LINKEDIN
            cleaned.contains("facebook.com", ignoreCase = true) ||
                cleaned.contains("fb.watch", ignoreCase = true) -> InsightSource.FACEBOOK
            else -> InsightSource.MANUAL_NOTE
        }

        val ai = AiContextAnalyzer.analyzeSocialPost(
            rawText = cleaned,
            source = detectedSource,
            profile = profile,
            geminiApiKey = geminiApiKey
        )

        val dateLabel = SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date())
        val keywords = (profile.matchKeywords().filter { cleaned.lowercase().contains(it) } + ai.tags)
            .distinct()
            .take(5)

        return ContextInsight(
            source = detectedSource,
            title = ai.title,
            summary = ai.summary,
            dateLabel = dateLabel,
            matchedKeywords = keywords,
            aiContextSummary = ai.aiContextSummary,
            detectedLabels = ai.tags,
            aiAnalyzedBy = ai.analyzedBy
        )
    }

    /**
     * Analyzes a screenshot of a Facebook or LinkedIn post using OCR + Multimodal AI Vision.
     */
    suspend fun analyzeSocialScreenshotUri(
        context: Context,
        uri: Uri,
        source: InsightSource,
        profile: SpouseProfile,
        geminiApiKey: String
    ): ContextInsight {
        val ai = AiContextAnalyzer.analyzeSocialScreenshot(
            context = context,
            screenshotUriString = uri.toString(),
            source = source,
            profile = profile,
            geminiApiKey = geminiApiKey
        )
        val dateLabel = SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date())
        return ContextInsight(
            source = source,
            title = ai.title,
            summary = ai.summary,
            dateLabel = dateLabel,
            matchedKeywords = ai.tags,
            aiContextSummary = ai.aiContextSummary,
            detectedLabels = ai.tags,
            aiAnalyzedBy = ai.analyzedBy
        )
    }

    private suspend fun fetchFacebookGraphPosts(
        token: String,
        profile: SpouseProfile,
        geminiApiKey: String
    ): SocialSyncResult {
        return try {
            val endpoint = "https://graph.facebook.com/v19.0/me/posts?fields=message,story,created_time&limit=8&access_token=$token"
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
                    insights = emptyList(),
                    statusMessage = "Graph token returned HTTP $code — opening in-app Facebook Reader instead.",
                    openInteractiveWebReader = true,
                    resolvedUrl = resolveFacebookUrl(profile)
                )
            }

            val data = json.parseToJsonElement(body).jsonObject["data"]?.jsonArray.orEmpty()
            val insights = mutableListOf<ContextInsight>()
            for ((idx, el) in data.withIndex()) {
                val obj = el.jsonObject
                val message = obj["message"]?.jsonPrimitive?.content
                    ?: obj["story"]?.jsonPrimitive?.content
                    ?: continue
                val created = obj["created_time"]?.jsonPrimitive?.content?.take(10).orEmpty()
                val ai = AiContextAnalyzer.analyzeSocialPost(
                    rawText = message,
                    source = InsightSource.FACEBOOK,
                    profile = profile,
                    geminiApiKey = if (idx < 3) geminiApiKey else ""
                )
                insights += ContextInsight(
                    source = InsightSource.FACEBOOK,
                    title = ai.title,
                    summary = ai.summary,
                    dateLabel = created.ifBlank { "Recent Facebook post" },
                    matchedKeywords = ai.tags,
                    aiContextSummary = ai.aiContextSummary,
                    detectedLabels = ai.tags,
                    aiAnalyzedBy = ai.analyzedBy
                )
            }

            SocialSyncResult(
                insights = insights,
                statusMessage = if (insights.isNotEmpty()) {
                    "Synced & AI-analyzed ${insights.size} Facebook posts!"
                } else {
                    "Connected to Graph API, no text posts returned. Opening Facebook Reader..."
                },
                openInteractiveWebReader = insights.isEmpty(),
                resolvedUrl = resolveFacebookUrl(profile)
            )
        } catch (_: Exception) {
            SocialSyncResult(
                insights = emptyList(),
                statusMessage = "Opening in-app Facebook Reader so you can view & AI-capture her posts directly.",
                openInteractiveWebReader = true,
                resolvedUrl = resolveFacebookUrl(profile)
            )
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
                    "Opening LinkedIn Reader to capture posts directly.",
                    openInteractiveWebReader = true,
                    resolvedUrl = resolveLinkedInUrl(profile)
                )
            }

            val obj = json.parseToJsonElement(body).jsonObject
            val name = obj["name"]?.jsonPrimitive?.content ?: profile.fullName.ifBlank { "Partner" }
            val insight = ContextInsight(
                source = InsightSource.LINKEDIN,
                title = "LinkedIn Profile Connected",
                summary = "Connected LinkedIn account for $name.",
                dateLabel = SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date()),
                matchedKeywords = listOf(name.lowercase(), "linkedin"),
                aiContextSummary = "LinkedIn connected for $name — celebrate her career milestones.",
                aiAnalyzedBy = "LinkedIn API"
            )
            SocialSyncResult(listOf(insight), "Synced LinkedIn profile via API.")
        } catch (_: Exception) {
            SocialSyncResult(
                emptyList(),
                "Opening LinkedIn Reader so you can view & AI-capture her updates directly.",
                openInteractiveWebReader = true,
                resolvedUrl = resolveLinkedInUrl(profile)
            )
        }
    }

    private suspend fun fetchPublicPreviewOrFallbackToReader(
        publicUrl: String,
        readerUrl: String,
        source: InsightSource,
        profile: SpouseProfile,
        geminiApiKey: String
    ): SocialSyncResult {
        // Try link-preview user agent first (how messaging apps read public OpenGraph previews)
        val userAgents = listOf(
            "facebookexternalhit/1.1 (+http://www.facebook.com/externalhit_uatext.php)",
            "Twitterbot/1.0"
        )

        for (ua in userAgents) {
            try {
                val conn = (URL(publicUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", ua)
                    setRequestProperty("Accept-Language", "en-US,en;q=0.9")
                    connectTimeout = 7_000
                    readTimeout = 8_000
                }
                val code = conn.responseCode
                val html = if (code in 200..299) {
                    conn.inputStream.bufferedReader().use { it.readText() }.take(100_000)
                } else {
                    ""
                }
                conn.disconnect()

                if (html.isNotBlank()) {
                    val ogTitle = extractMetaContent(html, "og:title")
                    val ogDesc = extractMetaContent(html, "og:description")
                        ?: extractMetaContent(html, "description")

                    val combined = "${ogTitle.orEmpty()} ${ogDesc.orEmpty()}".trim()
                    val isLoginWall = combined.isBlank() ||
                        listOf(
                            "log in", "log into facebook", "sign in", "join linkedin",
                            "security verification", "facebook helps you connect", "create an account"
                        ).any { combined.contains(it, ignoreCase = true) }

                    if (!isLoginWall && !ogDesc.isNullOrBlank() && ogDesc.length > 25) {
                        val decoded = "${decodeHtml(ogTitle.orEmpty())}: ${decodeHtml(ogDesc)}"
                        val ai = AiContextAnalyzer.analyzeSocialPost(
                            rawText = decoded,
                            source = source,
                            profile = profile,
                            geminiApiKey = geminiApiKey
                        )
                        val insight = ContextInsight(
                            source = source,
                            title = ai.title,
                            summary = ai.summary,
                            dateLabel = SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date()),
                            matchedKeywords = ai.tags,
                            aiContextSummary = ai.aiContextSummary,
                            detectedLabels = ai.tags,
                            aiAnalyzedBy = ai.analyzedBy
                        )
                        return SocialSyncResult(
                            insights = listOf(insight),
                            statusMessage = "AI-analyzed public ${source.displayName} preview! Tap 'Browser Reader' anytime to read private posts."
                        )
                    }
                }
            } catch (_: Exception) {
                // Fall through to authenticated in-app WebView reader
            }
        }

        // Instead of failing with a "blocked" error, launch the In-App Authenticated WebView Reader
        return SocialSyncResult(
            insights = emptyList(),
            statusMessage = "${source.displayName} requires an authenticated browser session for private profiles — opened In-App ${source.displayName} Reader!",
            openInteractiveWebReader = true,
            resolvedUrl = readerUrl
        )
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
        .replace("&#x27;", "'")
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
}
