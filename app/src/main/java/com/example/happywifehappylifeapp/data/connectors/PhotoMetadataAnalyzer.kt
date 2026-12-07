package com.example.happywifehappylifeapp.data.connectors

import android.content.ContentUris
import android.content.Context
import android.location.Geocoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import com.example.happywifehappylifeapp.data.model.ContextInsight
import com.example.happywifehappylifeapp.data.model.InsightSource
import com.example.happywifehappylifeapp.data.model.SpouseProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PhotoScanResult(
    val insights: List<ContextInsight>,
    val scannedCount: Int,
    val statusMessage: String
)

object PhotoMetadataAnalyzer {

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Analyzes photos selected via the native Android Photo Picker (which includes Google Photos cloud items).
     * Copies selected photos into app-private imported_photos storage so URIs stay accessible for
     * scheduled notifications and MMS attachments even after picker URI permission expires.
     */
    suspend fun analyzePickedPhotos(
        context: Context,
        uris: List<Uri>,
        profile: SpouseProfile
    ): PhotoScanResult = withContext(Dispatchers.IO) {
        val keywords = profile.matchKeywords()
        val insights = mutableListOf<ContextInsight>()
        val importedDir = File(context.filesDir, "imported_photos").apply { mkdirs() }

        for (uri in uris) {
            val displayName = queryDisplayName(context, uri) ?: "Google Photo"
            val exifInfo = extractExifInfo(context, uri)
            val persistedUri = copyUriToLocalCache(context, uri, importedDir) ?: uri.toString()

            val searchableBlob = listOfNotNull(
                displayName,
                exifInfo.description,
                exifInfo.artist,
                exifInfo.locationLabel
            ).joinToString(" ").lowercase()

            val matched = keywords.filter { searchableBlob.contains(it) }.ifEmpty {
                listOf(profile.firstName.ifBlank { "Google Photos" })
            }

            val title = buildPhotoTitle(exifInfo.locationLabel, exifInfo.dateLabel, displayName)
            val summary = buildString {
                append("Photo memory ")
                if (!exifInfo.dateLabel.isNullOrBlank()) {
                    append("taken on ${exifInfo.dateLabel} ")
                }
                if (!exifInfo.locationLabel.isNullOrBlank()) {
                    append("near ${exifInfo.locationLabel} ")
                }
                if (!exifInfo.description.isNullOrBlank()) {
                    append("— \"${exifInfo.description}\" ")
                } else {
                    append("(${cleanFileName(displayName)}) ")
                }
                append("linked to ${profile.firstName.ifBlank { "your partner" }}.")
            }.trim()

            insights += ContextInsight(
                source = InsightSource.GOOGLE_PHOTOS,
                title = title,
                summary = summary,
                dateLabel = exifInfo.dateLabel ?: "Selected photo",
                locationLabel = exifInfo.locationLabel,
                matchedKeywords = matched,
                photoUri = persistedUri
            )
        }

        val status = if (insights.isEmpty()) {
            "No photos selected."
        } else {
            "Imported ${insights.size} photo${if (insights.size == 1) "" else "s"} with EXIF date & location analysis."
        }
        PhotoScanResult(insights = insights, scannedCount = uris.size, statusMessage = status)
    }

    /**
     * Scans device MediaStore photos (including Google Photos downloaded/synced folders) for filenames,
     * album/bucket names, relative paths, or EXIF metadata (ImageDescription/UserComment/Artist)
     * matching the spouse's name, nickname, or configured Google Photos keyword.
     */
    suspend fun scanDevicePhotosMatchingProfile(
        context: Context,
        profile: SpouseProfile,
        maxMatches: Int = 25
    ): PhotoScanResult = withContext(Dispatchers.IO) {
        val keywords = profile.matchKeywords()
        if (keywords.isEmpty()) {
            return@withContext PhotoScanResult(
                insights = emptyList(),
                scannedCount = 0,
                statusMessage = "Add your partner's name or photo keyword in Profile before scanning."
            )
        }

        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Images.Media.RELATIVE_PATH,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_ADDED
        )

        val matchedInsights = mutableListOf<ContextInsight>()
        var scannedCount = 0

        try {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                "${MediaStore.Images.Media.DATE_TAKEN} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val bucketCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                val pathCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.RELATIVE_PATH)
                val dateTakenCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
                val dateAddedCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)

                while (cursor.moveToNext() && scannedCount < 250 && matchedInsights.size < maxMatches) {
                    scannedCount++
                    val id = cursor.getLong(idCol)
                    val displayName = cursor.getString(nameCol).orEmpty()
                    val bucket = cursor.getString(bucketCol).orEmpty()
                    val relPath = cursor.getString(pathCol).orEmpty()
                    val dateTaken = cursor.getLong(dateTakenCol)
                    val dateAdded = cursor.getLong(dateAddedCol) * 1000L

                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        id
                    )

                    val mediaBlob = "$displayName $bucket $relPath".lowercase()
                    var matchedKeys = keywords.filter { mediaBlob.contains(it) }

                    // Inspect EXIF metadata (description/comment/artist/GPS) for deeper metadata matching
                    val exifInfo = if (matchedKeys.isNotEmpty() || scannedCount <= 60) {
                        extractExifInfo(context, contentUri)
                    } else {
                        ExifMetadata()
                    }

                    if (matchedKeys.isEmpty()) {
                        val exifBlob = listOfNotNull(
                            exifInfo.description,
                            exifInfo.artist,
                            exifInfo.locationLabel
                        ).joinToString(" ").lowercase()
                        matchedKeys = keywords.filter { exifBlob.contains(it) }
                    }

                    if (matchedKeys.isNotEmpty()) {
                        val formattedDate = exifInfo.dateLabel ?: formatEpochDate(
                            if (dateTaken > 0L) dateTaken else dateAdded
                        )
                        val title = buildPhotoTitle(exifInfo.locationLabel, formattedDate, bucket.ifBlank { displayName })
                        val summary = buildString {
                            append("Matched metadata (${matchedKeys.joinToString(", ")})")
                            if (bucket.isNotBlank()) append(" in album '$bucket'")
                            if (!formattedDate.isNullOrBlank()) append(" from $formattedDate")
                            if (!exifInfo.locationLabel.isNullOrBlank()) append(" near ${exifInfo.locationLabel}")
                            if (!exifInfo.description.isNullOrBlank()) append(" — \"${exifInfo.description}\"")
                            append(".")
                        }

                        matchedInsights += ContextInsight(
                            source = InsightSource.GOOGLE_PHOTOS,
                            title = title,
                            summary = summary,
                            dateLabel = formattedDate ?: "Device photo",
                            locationLabel = exifInfo.locationLabel,
                            matchedKeywords = matchedKeys,
                            photoUri = contentUri.toString()
                        )
                    }
                }
            }
        } catch (_: SecurityException) {
            return@withContext PhotoScanResult(
                insights = emptyList(),
                scannedCount = 0,
                statusMessage = "Photo permission needed to scan device albums. You can also use 'Pick from Google Photos'."
            )
        } catch (e: Exception) {
            return@withContext PhotoScanResult(
                insights = emptyList(),
                scannedCount = scannedCount,
                statusMessage = "Scan encountered an issue: ${e.localizedMessage ?: "unknown error"}"
            )
        }

        val status = if (matchedInsights.isEmpty()) {
            "Scanned $scannedCount device photos; none had filename/album/EXIF matching '${keywords.first()}'. Try 'Pick from Google Photos' to select photos directly!"
        } else {
            "Found ${matchedInsights.size} matching photo${if (matchedInsights.size == 1) "" else "s"} out of $scannedCount scanned."
        }
        PhotoScanResult(matchedInsights, scannedCount, status)
    }

    /**
     * Queries Google Photos Library API when an OAuth access token is configured,
     * filtering media items whose description or filename metadata matches the spouse's profile keywords.
     */
    suspend fun syncGooglePhotosCloudApi(
        accessToken: String,
        profile: SpouseProfile
    ): PhotoScanResult = withContext(Dispatchers.IO) {
        val token = accessToken.trim()
        if (token.isEmpty()) {
            return@withContext PhotoScanResult(
                insights = emptyList(),
                scannedCount = 0,
                statusMessage = "No Google Photos OAuth token set. Use 'Pick from Google Photos' (works with no token!) or add an OAuth token in Profile > Integrations."
            )
        }
        val keywords = profile.matchKeywords()
        if (keywords.isEmpty()) {
            return@withContext PhotoScanResult(
                insights = emptyList(),
                scannedCount = 0,
                statusMessage = "Enter your partner's name in Profile first so Google Photos metadata can be matched."
            )
        }

        return@withContext try {
            val url = URL("https://photoslibrary.googleapis.com/v1/mediaItems?pageSize=50")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Accept", "application/json")
                connectTimeout = 10_000
                readTimeout = 12_000
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            conn.disconnect()

            if (code !in 200..299) {
                return@withContext PhotoScanResult(
                    insights = emptyList(),
                    scannedCount = 0,
                    statusMessage = "Google Photos API returned HTTP $code. Check that your OAuth token is valid & has photoslibrary.readonly scope."
                )
            }

            val root = json.parseToJsonElement(body).jsonObject
            val mediaItems = root["mediaItems"]?.jsonArray.orEmpty()
            val matched = mutableListOf<ContextInsight>()

            for (item in mediaItems) {
                val obj = item.jsonObject
                val filename = obj["filename"]?.jsonPrimitive?.content.orEmpty()
                val description = obj["description"]?.jsonPrimitive?.content.orEmpty()
                val baseUrl = obj["baseUrl"]?.jsonPrimitive?.content
                val creationTime = obj["mediaMetadata"]?.jsonObject
                    ?.get("creationTime")?.jsonPrimitive?.content.orEmpty()

                val blob = "$filename $description".lowercase()
                val hits = keywords.filter { blob.contains(it) }
                if (hits.isNotEmpty()) {
                    val dateLabel = creationTime.take(10).ifBlank { "Google Photos" }
                    matched += ContextInsight(
                        source = InsightSource.GOOGLE_PHOTOS,
                        title = description.ifBlank { cleanFileName(filename) }.take(48),
                        summary = buildString {
                            append("Google Photos cloud item matching ${hits.joinToString(", ")}")
                            if (description.isNotBlank()) append(": \"$description\"")
                            if (dateLabel.isNotBlank()) append(" ($dateLabel)")
                        },
                        dateLabel = dateLabel,
                        matchedKeywords = hits,
                        photoUri = baseUrl?.let { "$it=w1080" }
                    )
                }
            }

            PhotoScanResult(
                insights = matched,
                scannedCount = mediaItems.size,
                statusMessage = if (matched.isNotEmpty()) {
                    "Synced ${matched.size} Google Photos matching ${profile.firstName} (from ${mediaItems.size} recent items)."
                } else {
                    "Checked ${mediaItems.size} Google Photos cloud items; none had descriptions/filenames matching ${keywords.first()}."
                }
            )
        } catch (e: Exception) {
            PhotoScanResult(
                insights = emptyList(),
                scannedCount = 0,
                statusMessage = "Could not reach Google Photos API: ${e.localizedMessage ?: "network error"}"
            )
        }
    }

    private data class ExifMetadata(
        val dateLabel: String? = null,
        val description: String? = null,
        val artist: String? = null,
        val locationLabel: String? = null
    )

    private fun extractExifInfo(context: Context, uri: Uri): ExifMetadata {
        return try {
            val stream = context.contentResolver.openInputStream(uri) ?: return ExifMetadata()
            stream.use { input ->
                val exif = ExifInterface(input)
                val rawDate = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
                val formattedDate = rawDate?.let { parseExifDate(it) }
                val description = listOfNotNull(
                    exif.getAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION),
                    exif.getAttribute(ExifInterface.TAG_USER_COMMENT)
                ).map { it.trim() }.firstOrNull { it.isNotBlank() }
                val artist = exif.getAttribute(ExifInterface.TAG_ARTIST)?.trim()?.takeIf { it.isNotBlank() }
                val latLong = exif.latLong
                val location = if (latLong != null) {
                    reverseGeocodeCity(context, latLong[0], latLong[1])
                } else {
                    null
                }
                ExifMetadata(
                    dateLabel = formattedDate,
                    description = description,
                    artist = artist,
                    locationLabel = location
                )
            }
        } catch (_: Exception) {
            ExifMetadata()
        }
    }

    private fun parseExifDate(raw: String): String? {
        return try {
            val inFmt = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US)
            val outFmt = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
            val date = inFmt.parse(raw) ?: return null
            outFmt.format(date)
        } catch (_: Exception) {
            raw.take(10)
        }
    }

    private fun formatEpochDate(millis: Long): String? {
        if (millis <= 0L) return null
        return SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(millis))
    }

    @Suppress("DEPRECATION")
    private fun reverseGeocodeCity(context: Context, lat: Double, lng: Double): String? {
        if (!Geocoder.isPresent()) return null
        return try {
            val geocoder = Geocoder(context, Locale.getDefault())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                var resolved: String? = null
                val latch = java.util.concurrent.CountDownLatch(1)
                geocoder.getFromLocation(lat, lng, 1) { addresses ->
                    val addr = addresses.firstOrNull()
                    resolved = listOfNotNull(addr?.locality ?: addr?.subAdminArea, addr?.adminArea)
                        .distinct()
                        .joinToString(", ")
                        .takeIf { it.isNotBlank() }
                    latch.countDown()
                }
                latch.await(2, java.util.concurrent.TimeUnit.SECONDS)
                resolved
            } else {
                val addr = geocoder.getFromLocation(lat, lng, 1)?.firstOrNull()
                listOfNotNull(addr?.locality ?: addr?.subAdminArea, addr?.adminArea)
                    .distinct()
                    .joinToString(", ")
                    .takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        } catch (_: Exception) {
            null
        }
    }

    private fun copyUriToLocalCache(context: Context, uri: Uri, targetDir: File): String? {
        return try {
            val file = File(targetDir, "photo_${System.currentTimeMillis()}_${uri.hashCode()}.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
            Uri.fromFile(file).toString()
        } catch (_: Exception) {
            null
        }
    }

    private fun buildPhotoTitle(location: String?, date: String?, fallbackName: String): String {
        return when {
            !location.isNullOrBlank() && !date.isNullOrBlank() -> "Memory in $location ($date)"
            !location.isNullOrBlank() -> "Memory from $location"
            !date.isNullOrBlank() -> "Photo Memory · $date"
            else -> cleanFileName(fallbackName)
        }
    }

    private fun cleanFileName(name: String): String {
        return name.substringBeforeLast('.')
            .replace('_', ' ')
            .replace('-', ' ')
            .trim()
            .ifBlank { "Shared Photo" }
    }
}
