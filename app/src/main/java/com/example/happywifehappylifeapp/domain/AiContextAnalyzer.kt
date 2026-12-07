package com.example.happywifehappylifeapp.domain

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.example.happywifehappylifeapp.data.model.InsightSource
import com.example.happywifehappylifeapp.data.model.SpouseProfile
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class PhotoAiAnalysis(
    val title: String,
    val summary: String,
    val aiContextSummary: String,
    val detectedLabels: List<String>,
    val analyzedBy: String
)

data class SocialPostAiAnalysis(
    val title: String,
    val summary: String,
    val aiContextSummary: String,
    val tags: List<String>,
    val analyzedBy: String
)

object AiContextAnalyzer {

    private val json = Json { ignoreUnknownKeys = true }

    private const val GEMINI_MODEL = "gemini-2.5-flash"

    /**
     * Analyzes a photo using on-device ML Kit Vision (Image Labeling + OCR) and, when a Gemini API key
     * is configured, Gemini 2.5 Flash Multimodal Vision for deep visual & emotional scene understanding.
     */
    suspend fun analyzePhoto(
        context: Context,
        photoUriString: String,
        dateLabel: String?,
        locationLabel: String?,
        exifDescription: String?,
        profile: SpouseProfile,
        geminiApiKey: String
    ): PhotoAiAnalysis = withContext(Dispatchers.IO) {
        val bitmap = loadScaledBitmap(context, photoUriString, maxDim = 768)

        val mlLabels = if (bitmap != null) runOnDeviceImageLabeling(bitmap) else emptyList()
        val ocrText = if (bitmap != null) runOnDeviceTextRecognition(bitmap) else ""

        // Tier 1: Gemini 2.5 Flash Multimodal Vision (when API key is provided)
        if (geminiApiKey.isNotBlank() && bitmap != null) {
            val geminiResult = tryGeminiVisionPhotoAnalysis(
                apiKey = geminiApiKey.trim(),
                bitmap = bitmap,
                dateLabel = dateLabel,
                locationLabel = locationLabel,
                exifDescription = exifDescription,
                mlLabels = mlLabels,
                ocrText = ocrText,
                profile = profile
            )
            if (geminiResult != null) {
                return@withContext geminiResult
            }
        }

        // Tier 2: On-Device ML Kit Vision + EXIF contextual synthesis (works 100% offline with zero key)
        val curatedLabels = filterMeaningfulVisualLabels(mlLabels)
        val scenePhrase = describeLabelsNaturally(curatedLabels)
        val whereWhen = listOfNotNull(
            locationLabel?.let { "in $it" },
            dateLabel?.takeIf { it.isNotBlank() && !it.equals("Selected photo", ignoreCase = true) }?.let { "on $it" }
        ).joinToString(" ")

        val title = when {
            curatedLabels.isNotEmpty() && !locationLabel.isNullOrBlank() ->
                "${curatedLabels.first()} in $locationLabel"
            curatedLabels.isNotEmpty() && !dateLabel.isNullOrBlank() ->
                "${curatedLabels.first()} Memory · $dateLabel"
            !locationLabel.isNullOrBlank() ->
                "Memory in $locationLabel"
            curatedLabels.isNotEmpty() ->
                "${curatedLabels.take(2).joinToString(" & ")} Moment"
            else -> "Photo Memory"
        }

        val visualInsight = buildString {
            if (scenePhrase.isNotBlank()) {
                append("Visual scene shows $scenePhrase")
            } else {
                append("A special shared photo")
            }
            if (whereWhen.isNotBlank()) append(" $whereWhen")
            if (!exifDescription.isNullOrBlank()) append(" — \"$exifDescription\"")
            if (ocrText.length in 4..80) {
                append(". Visible text: \"${ocrText.replace("\n", " ").trim()}\"")
            }
            append(".")
        }

        val summary = buildString {
            append(visualInsight)
            if (curatedLabels.isNotEmpty()) {
                append(" Detected: ${curatedLabels.take(5).joinToString(", ")}.")
            }
        }

        PhotoAiAnalysis(
            title = title.take(56),
            summary = summary,
            aiContextSummary = visualInsight,
            detectedLabels = curatedLabels.take(6),
            analyzedBy = if (curatedLabels.isNotEmpty()) "On-Device ML Kit Vision" else "Photo Metadata Analyzer"
        )
    }

    /**
     * Runs a Facebook/LinkedIn post (pasted, shared, or captured from the in-app WebView) through
     * Gemini 2.5 Flash (when configured) or on-device semantic cleaning/understanding.
     */
    suspend fun analyzeSocialPost(
        rawText: String,
        source: InsightSource,
        profile: SpouseProfile,
        geminiApiKey: String
    ): SocialPostAiAnalysis = withContext(Dispatchers.IO) {
        val cleaned = cleanWebCaptureNoise(rawText)

        if (geminiApiKey.isNotBlank()) {
            val geminiResult = tryGeminiSocialPostAnalysis(
                apiKey = geminiApiKey.trim(),
                rawText = cleaned,
                source = source,
                profile = profile
            )
            if (geminiResult != null) {
                return@withContext geminiResult
            }
        }

        val mood = detectMoodAndAngle(cleaned, source)
        val snippet = extractCorePostSnippet(cleaned)
        val title = detectSmartTitle(cleaned, source)
        val tags = extractSemanticTags(cleaned, source)

        val aiContext = "From ${source.displayName}: $snippet. Emotional angle: $mood"

        SocialPostAiAnalysis(
            title = title,
            summary = snippet,
            aiContextSummary = aiContext,
            tags = tags,
            analyzedBy = "On-Device Context AI"
        )
    }

    /**
     * Reads a screenshot of a Facebook or LinkedIn post using Gemini Vision (if configured)
     * plus On-Device ML Kit OCR & Image Labeling.
     */
    suspend fun analyzeSocialScreenshot(
        context: Context,
        screenshotUriString: String,
        source: InsightSource,
        profile: SpouseProfile,
        geminiApiKey: String
    ): SocialPostAiAnalysis = withContext(Dispatchers.IO) {
        val bitmap = loadScaledBitmap(context, screenshotUriString, maxDim = 1024)
        val ocrText = if (bitmap != null) runOnDeviceTextRecognition(bitmap) else ""
        val mlLabels = if (bitmap != null) filterMeaningfulVisualLabels(runOnDeviceImageLabeling(bitmap)) else emptyList()

        if (geminiApiKey.isNotBlank() && bitmap != null) {
            val geminiResult = tryGeminiScreenshotAnalysis(
                apiKey = geminiApiKey.trim(),
                bitmap = bitmap,
                source = source,
                ocrHint = ocrText,
                profile = profile
            )
            if (geminiResult != null) {
                return@withContext geminiResult
            }
        }

        val cleanedOcr = cleanWebCaptureNoise(ocrText)
        if (cleanedOcr.isBlank()) {
            return@withContext SocialPostAiAnalysis(
                title = "${source.displayName} Screenshot",
                summary = if (mlLabels.isNotEmpty()) {
                    "Shared ${source.displayName} image showing ${describeLabelsNaturally(mlLabels)}."
                } else {
                    "Imported ${source.displayName} screenshot."
                },
                aiContextSummary = "Visual screenshot from ${source.displayName}${if (mlLabels.isNotEmpty()) " featuring ${mlLabels.take(4).joinToString(", ")}" else ""}.",
                tags = (mlLabels + source.displayName.lowercase()).distinct().take(6),
                analyzedBy = "On-Device ML Kit OCR + Vision"
            )
        }

        val fallback = analyzeSocialPost(
            rawText = cleanedOcr,
            source = source,
            profile = profile,
            geminiApiKey = ""
        )
        fallback.copy(
            tags = (fallback.tags + mlLabels).distinct().take(6),
            analyzedBy = "On-Device ML Kit OCR + Vision"
        )
    }

    suspend fun testGeminiConnection(apiKey: String): Result<String> = withContext(Dispatchers.IO) {
        val trimmed = apiKey.trim()
        if (trimmed.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Enter a Gemini API key first."))
        }
        return@withContext try {
            val payload = buildJsonObject {
                put("contents", buildJsonArray {
                    add(buildJsonObject {
                        put("parts", buildJsonArray {
                            add(buildJsonObject {
                                put("text", JsonPrimitive("Reply with only: OK"))
                            })
                        })
                    })
                })
            }.toString()

            val reply = callGeminiEndpoint(trimmed, payload)
            if (reply != null) {
                Result.success("Connected to Gemini 2.5 Flash! Multimodal photo & post AI analysis is active.")
            } else {
                Result.failure(IllegalStateException("Gemini API key was rejected or unreachable."))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Helper exposed to MessageGeneratorEngine to encode an attached photo for multimodal drafting.
     */
    suspend fun encodePhotoBase64(context: Context, photoUriString: String): String? =
        withContext(Dispatchers.IO) {
            val bitmap = loadScaledBitmap(context, photoUriString, maxDim = 640) ?: return@withContext null
            bitmapToBase64Jpeg(bitmap, quality = 78)
        }

    // --- Gemini Multimodal REST Calls ---

    private fun tryGeminiVisionPhotoAnalysis(
        apiKey: String,
        bitmap: Bitmap,
        dateLabel: String?,
        locationLabel: String?,
        exifDescription: String?,
        mlLabels: List<String>,
        ocrText: String,
        profile: SpouseProfile
    ): PhotoAiAnalysis? {
        return try {
            val base64Image = bitmapToBase64Jpeg(bitmap, quality = 80)
            val prompt = buildString {
                appendLine("Analyze this photo for a relationship app that helps a loving partner write thoughtful, warm text messages to ${profile.fullName.ifBlank { "his partner" }}.")
                if (!dateLabel.isNullOrBlank()) appendLine("Photo date metadata: $dateLabel")
                if (!locationLabel.isNullOrBlank()) appendLine("Photo GPS location: $locationLabel")
                if (!exifDescription.isNullOrBlank()) appendLine("Photo caption metadata: $exifDescription")
                if (mlLabels.isNotEmpty()) appendLine("Visual hints: ${mlLabels.take(8).joinToString(", ")}")
                if (ocrText.isNotBlank()) appendLine("Visible text in photo: ${ocrText.take(120)}")
                appendLine("Return ONLY valid JSON with these exact keys:")
                appendLine("""{"title":"3-6 word evocative memory title","sceneDescription":"1-2 vivid, warm sentences describing what is happening in the photo (people, mood, setting, activity, clothing/details)","emotionalAngle":"1 short sentence suggesting what makes this a sweet memory to mention in a text","tags":["tag1","tag2","tag3","tag4"]}""")
            }

            val payload = buildMultimodalPayload(prompt, base64Image, jsonResponse = true)
            val raw = callGeminiEndpoint(apiKey, payload) ?: return null
            val obj = parseJsonLoose(raw) ?: return null

            val title = obj["title"]?.jsonPrimitive?.content?.trim().orEmpty().ifBlank { "Shared Photo Memory" }
            val scene = obj["sceneDescription"]?.jsonPrimitive?.content?.trim().orEmpty()
            val angle = obj["emotionalAngle"]?.jsonPrimitive?.content?.trim().orEmpty()
            val tags = obj["tags"]?.jsonArray?.mapNotNull { it.jsonPrimitive.content.trim().takeIf { s -> s.isNotBlank() } }.orEmpty()

            if (scene.isBlank()) return null

            val combinedContext = buildString {
                append(scene)
                if (angle.isNotBlank()) append(" $angle")
            }.trim()

            PhotoAiAnalysis(
                title = title.take(56),
                summary = scene,
                aiContextSummary = combinedContext,
                detectedLabels = (tags + mlLabels).distinct().take(6),
                analyzedBy = "Gemini 2.5 Flash Vision"
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun tryGeminiSocialPostAnalysis(
        apiKey: String,
        rawText: String,
        source: InsightSource,
        profile: SpouseProfile
    ): SocialPostAiAnalysis? {
        return try {
            val prompt = buildString {
                appendLine("You are analyzing a ${source.displayName} post or profile page text belonging to ${profile.fullName.ifBlank { "the user's significant other" }}.")
                appendLine("Ignore any navigation menus, Like/Comment/Share buttons, or UI clutter. Extract the most meaningful recent post, update, interest, or milestone.")
                appendLine("Raw text:")
                appendLine(rawText.take(3500))
                appendLine("Return ONLY valid JSON with these exact keys:")
                appendLine("""{"title":"3-6 word headline of the post/update","summary":"1-2 clear sentences summarizing what she shared or experienced","emotionalAngle":"1 short sentence explaining her mood and a warm, thoughtful way her partner can follow up in a text","tags":["tag1","tag2","tag3"]}""")
            }

            val payload = buildJsonObject {
                put("contents", buildJsonArray {
                    add(buildJsonObject {
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", JsonPrimitive(prompt)) })
                        })
                    })
                })
                put("generationConfig", buildJsonObject {
                    put("responseMimeType", JsonPrimitive("application/json"))
                })
            }.toString()

            val raw = callGeminiEndpoint(apiKey, payload) ?: return null
            val obj = parseJsonLoose(raw) ?: return null

            val title = obj["title"]?.jsonPrimitive?.content?.trim().orEmpty().ifBlank { "${source.displayName} Highlight" }
            val summary = obj["summary"]?.jsonPrimitive?.content?.trim().orEmpty()
            val angle = obj["emotionalAngle"]?.jsonPrimitive?.content?.trim().orEmpty()
            val tags = obj["tags"]?.jsonArray?.mapNotNull { it.jsonPrimitive.content.trim().takeIf { s -> s.isNotBlank() } }.orEmpty()

            if (summary.isBlank()) return null

            SocialPostAiAnalysis(
                title = title.take(60),
                summary = summary,
                aiContextSummary = buildString {
                    append(summary)
                    if (angle.isNotBlank()) append(" Suggested angle: $angle")
                },
                tags = tags.ifEmpty { listOf(source.displayName.lowercase()) }.take(5),
                analyzedBy = "Gemini 2.5 Flash AI"
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun tryGeminiScreenshotAnalysis(
        apiKey: String,
        bitmap: Bitmap,
        source: InsightSource,
        ocrHint: String,
        profile: SpouseProfile
    ): SocialPostAiAnalysis? {
        return try {
            val base64 = bitmapToBase64Jpeg(bitmap, quality = 82)
            val prompt = buildString {
                appendLine("This is a screenshot of a ${source.displayName} post or profile from ${profile.fullName.ifBlank { "the user's significant other" }}.")
                appendLine("Read both the post text AND any photo/visual shown inside the post. Ignore app chrome/buttons.")
                if (ocrHint.isNotBlank()) appendLine("OCR hint: ${ocrHint.take(500)}")
                appendLine("Return ONLY valid JSON with these exact keys:")
                appendLine("""{"title":"3-6 word headline","summary":"1-2 sentences describing what she posted and any photo in it","emotionalAngle":"1 short sentence suggesting a sweet, thoughtful way her partner can reference this in a text","tags":["tag1","tag2","tag3"]}""")
            }
            val payload = buildMultimodalPayload(prompt, base64, jsonResponse = true)
            val raw = callGeminiEndpoint(apiKey, payload) ?: return null
            val obj = parseJsonLoose(raw) ?: return null

            val title = obj["title"]?.jsonPrimitive?.content?.trim().orEmpty().ifBlank { "${source.displayName} Post" }
            val summary = obj["summary"]?.jsonPrimitive?.content?.trim().orEmpty()
            val angle = obj["emotionalAngle"]?.jsonPrimitive?.content?.trim().orEmpty()
            val tags = obj["tags"]?.jsonArray?.mapNotNull { it.jsonPrimitive.content.trim().takeIf { s -> s.isNotBlank() } }.orEmpty()

            if (summary.isBlank()) return null

            SocialPostAiAnalysis(
                title = title.take(60),
                summary = summary,
                aiContextSummary = buildString {
                    append(summary)
                    if (angle.isNotBlank()) append(" Suggested angle: $angle")
                },
                tags = tags.take(6),
                analyzedBy = "Gemini 2.5 Flash Vision"
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun buildMultimodalPayload(prompt: String, base64Jpeg: String, jsonResponse: Boolean): String {
        return buildJsonObject {
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("parts", buildJsonArray {
                        add(buildJsonObject {
                            put("text", JsonPrimitive(prompt))
                        })
                        add(buildJsonObject {
                            put("inline_data", buildJsonObject {
                                put("mime_type", JsonPrimitive("image/jpeg"))
                                put("data", JsonPrimitive(base64Jpeg))
                            })
                        })
                    })
                })
            })
            if (jsonResponse) {
                put("generationConfig", buildJsonObject {
                    put("responseMimeType", JsonPrimitive("application/json"))
                })
            }
        }.toString()
    }

    internal fun callGeminiEndpoint(apiKey: String, requestJson: String): String? {
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$GEMINI_MODEL:generateContent?key=$apiKey"
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            connectTimeout = 12_000
            readTimeout = 20_000
        }
        return try {
            conn.outputStream.use { it.write(requestJson.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val body = if (code in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                ""
            }
            if (body.isBlank()) return null
            val root = json.parseToJsonElement(body).jsonObject
            root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("content")?.jsonObject
                ?.get("parts")?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("text")?.jsonPrimitive?.content
                ?.trim()
                ?.takeIf { it.isNotBlank() }
        } finally {
            conn.disconnect()
        }
    }

    private fun parseJsonLoose(raw: String) = try {
        val stripped = raw
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = stripped.indexOf('{')
        val end = stripped.lastIndexOf('}')
        if (start >= 0 && end > start) {
            json.parseToJsonElement(stripped.substring(start, end + 1)).jsonObject
        } else {
            null
        }
    } catch (_: Exception) {
        null
    }

    // --- On-Device ML Kit Vision Helpers ---

    private suspend fun runOnDeviceImageLabeling(bitmap: Bitmap): List<String> {
        return try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val labeler = ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS)
            val labels = labeler.process(image).awaitTask()
            labels
                .filter { it.confidence >= 0.65f }
                .sortedByDescending { it.confidence }
                .map { it.text }
                .distinct()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun runOnDeviceTextRecognition(bitmap: Bitmap): String {
        return try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val result = recognizer.process(image).awaitTask()
            result.text.trim()
        } catch (_: Exception) {
            ""
        }
    }

    private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }
        addOnFailureListener { ex ->
            if (cont.isActive) cont.resumeWithException(ex)
        }
        addOnCanceledListener {
            cont.cancel()
        }
    }

    private fun loadScaledBitmap(context: Context, uriString: String, maxDim: Int): Bitmap? {
        return try {
            val uri = Uri.parse(uriString)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openStream(context, uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sampleSize = 1
            while (bounds.outWidth / sampleSize > maxDim * 2 || bounds.outHeight / sampleSize > maxDim * 2) {
                sampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = openStream(context, uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?: return null

            val maxSide = maxOf(decoded.width, decoded.height)
            if (maxSide <= maxDim) {
                decoded
            } else {
                val scale = maxDim.toFloat() / maxSide.toFloat()
                val scaled = Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * scale).toInt().coerceAtLeast(1),
                    (decoded.height * scale).toInt().coerceAtLeast(1),
                    true
                )
                if (scaled != decoded) decoded.recycle()
                scaled
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun openStream(context: Context, uri: Uri) = when (uri.scheme?.lowercase()) {
        "file" -> uri.path?.let { File(it) }?.takeIf { it.exists() }?.inputStream()
        "content" -> context.contentResolver.openInputStream(uri)
        "http", "https" -> URL(uri.toString()).openStream()
        else -> null
    }

    private fun bitmapToBase64Jpeg(bitmap: Bitmap, quality: Int): String {
        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, baos)
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    }

    // --- On-Device Semantic Helpers ---

    private val genericLabels = setOf(
        "photography", "snapshot", "photo", "image", "eyelash", "skin", "forehead",
        "cheek", "chin", "nose", "hair", "sleeve", "collar", "jaw", "eyebrow", "lip"
    )

    private fun filterMeaningfulVisualLabels(labels: List<String>): List<String> {
        val filtered = labels.filter { it.lowercase() !in genericLabels }
        return if (filtered.isNotEmpty()) filtered else labels.take(4)
    }

    private fun describeLabelsNaturally(labels: List<String>): String {
        if (labels.isEmpty()) return ""
        val lower = labels.map { it.lowercase() }
        val highlights = mutableListOf<String>()
        when {
            lower.any { it.contains("beach") || it.contains("ocean") || it.contains("sea") } -> highlights += "time by the water/beach"
            lower.any { it.contains("mountain") || it.contains("hiking") || it.contains("forest") } -> highlights += "an outdoor nature adventure"
            lower.any { it.contains("sunset") || it.contains("sunrise") || it.contains("sky") } -> highlights += "beautiful golden-hour skies"
        }
        when {
            lower.any { it.contains("coffee") || it.contains("cafe") || it.contains("drink") } -> highlights += "coffee or drinks together"
            lower.any { it.contains("food") || it.contains("restaurant") || it.contains("meal") || it.contains("dinner") } -> highlights += "a great meal out"
            lower.any { it.contains("flower") || it.contains("plant") || it.contains("garden") } -> highlights += "flowers and greenery"
            lower.any { it.contains("dog") || it.contains("cat") || it.contains("pet") } -> highlights += "a cute pet moment"
            lower.any { it.contains("wedding") || it.contains("party") || it.contains("celebration") } -> highlights += "a dressed-up celebration"
        }
        if (lower.any { it.contains("smile") || it.contains("happy") || it.contains("fun") || it.contains("selfie") }) {
            highlights += "warm smiles"
        }
        return if (highlights.isNotEmpty()) {
            highlights.distinct().joinToString(" with ")
        } else {
            labels.take(3).joinToString(", ").lowercase()
        }
    }

    private fun cleanWebCaptureNoise(raw: String): String {
        val noiseExact = setOf(
            "like", "comment", "share", "send", "follow", "add friend", "message",
            "more", "see more", "log in", "sign in", "home", "friends", "watch",
            "marketplace", "notifications", "menu", "photos", "posts", "about",
            "repost", "connect", "search", "all reactions:"
        )
        return raw.lines()
            .map { it.trim() }
            .filter { line ->
                line.length >= 4 &&
                    line.lowercase() !in noiseExact &&
                    !line.matches(Regex("^\\d+[KkMm]?\\s*(likes?|comments?|shares?|reactions?)$", RegexOption.IGNORE_CASE))
            }
            .distinct()
            .joinToString("\n")
            .take(2000)
    }

    private fun extractCorePostSnippet(cleaned: String): String {
        val bestParagraph = cleaned.lines()
            .filter { it.length >= 25 }
            .maxByOrNull { it.length }
            ?: cleaned
        return bestParagraph.replace(Regex("\\s+"), " ").trim().take(280)
    }

    private fun detectMoodAndAngle(text: String, source: InsightSource): String {
        val lower = text.lowercase()
        return when {
            listOf("promot", "launch", "milestone", "proud", "excited to announce", "award", "shipped", "new role")
                .any { lower.contains(it) } ->
                "She's celebrating an achievement — tell her how proud you are and celebrate her win."
            listOf("exhausted", "long week", "tired", "stressed", "crazy week", "busy", "monday")
                .any { lower.contains(it) } ->
                "She's had a draining stretch — offer encouragement, warmth, and something off her plate."
            listOf("trip", "vacation", "travel", "beach", "cabin", "mountain", "flight", "getaway")
                .any { lower.contains(it) } ->
                "She's in a travel/adventure mood — dream about or plan your next getaway together."
            listOf("coffee", "dinner", "brunch", "market", "flowers", "peonies", "baking", "food", "recipe")
                .any { lower.contains(it) } ->
                "She shared one of her little joys — surprise her or plan a date around it."
            source == InsightSource.LINKEDIN ->
                "Acknowledge her hard work and career dedication warmly."
            else ->
                "Reference what she shared to show you genuinely notice and love her world."
        }
    }

    private fun detectSmartTitle(text: String, source: InsightSource): String {
        val lower = text.lowercase()
        return when {
            listOf("promot", "new role", "new job", "excited to announce").any { lower.contains(it) } -> "Career Milestone"
            listOf("launch", "shipped", "project", "presentation", "keynote").any { lower.contains(it) } -> "Work Project Win"
            listOf("travel", "vacation", "beach", "mountain", "cabin", "trip").any { lower.contains(it) } -> "Travel Inspiration"
            listOf("coffee", "dinner", "brunch", "restaurant", "recipe", "baking").any { lower.contains(it) } -> "Foodie Highlight"
            listOf("flower", "garden", "market", "sunset", "walk", "hike").any { lower.contains(it) } -> "Everyday Joy"
            listOf("tired", "busy week", "long day", "exhausted").any { lower.contains(it) } -> "Needs Extra Encouragement"
            source == InsightSource.LINKEDIN -> "LinkedIn Update"
            source == InsightSource.FACEBOOK -> "Facebook Highlight"
            else -> "Personal Memory"
        }
    }

    private fun extractSemanticTags(text: String, source: InsightSource): List<String> {
        val lower = text.lowercase()
        val vocab = listOf(
            "work", "launch", "promotion", "travel", "beach", "coffee",
            "dinner", "flowers", "family", "weekend", "sunset", "music", "fitness", "pets"
        )
        return (listOf(source.displayName.lowercase()) + vocab.filter { lower.contains(it) })
            .distinct()
            .take(5)
    }
}
